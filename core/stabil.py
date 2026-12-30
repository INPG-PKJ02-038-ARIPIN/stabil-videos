"""Stabilizer mesh: Shi-Tomasi + Lucas-Kanade + homografi RANSAC + kisi gerak + penghalusan Gaussian."""
import cv2
import numpy as np

LK = dict(winSize=(21, 21), maxLevel=3)


def _gauss(a, sigma):
    r = int(4 * sigma + 0.5)
    k = np.exp(-0.5 * (np.arange(-r, r + 1) / sigma) ** 2)
    k /= k.sum()
    pad = np.pad(a, [(r, r)] + [(0, 0)] * (a.ndim - 1), mode="symmetric")
    out = np.zeros_like(a)
    for i, w in enumerate(k):
        out += w * pad[i:i + len(a)]
    return out


def _smooth_corr(path, sigma):
    """Selisih antara jalur halus dan jalur asli. Ujungnya dicerminkan agar gerak maju tidak tertahan."""
    n = len(path)
    pad = min(int(4 * sigma), n - 1)
    ext = np.concatenate([2 * path[0] - path[pad:0:-1], path, 2 * path[-1] - path[-2:-pad - 2:-1]])
    return _gauss(ext, sigma)[pad:pad + n] - path


def _median3(a):
    p = np.pad(a, ((1, 1), (1, 1), (0, 0)), mode="symmetric")
    h, w = a.shape[:2]
    return np.median(np.stack([p[y:y + h, x:x + w] for y in range(3) for x in range(3)]), axis=0)


class Motion:
    """Menerima frame satu per satu, menghitung gerak tiap titik kisi (dalam piksel frame asli)."""

    def __init__(self, w, h):
        self.scale = min(1.0, 720.0 / min(w, h))
        self.w, self.h = int(round(w * self.scale)), int(round(h * self.scale))
        cols, rows = (9, 15) if h >= w else (15, 9)
        gx, gy = np.linspace(0, self.w - 1, cols), np.linspace(0, self.h - 1, rows)
        self.v = np.stack(np.meshgrid(gx, gy), -1).astype(np.float32)
        self.prev = None
        self.moves = []

    def _features(self, g):
        out = []
        sy, sx = self.h // 8, self.w // 5
        for y in range(0, self.h - sy + 1, sy):
            for x in range(0, self.w - sx + 1, sx):
                p = cv2.goodFeaturesToTrack(g[y:y + sy, x:x + sx], 30, 0.01, 8)
                if p is not None:
                    out.append(p + np.float32([x, y]))
        return np.float32(np.vstack(out)) if out else None

    def push(self, frame):
        g = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)
        if self.scale < 1:
            g = cv2.resize(g, (self.w, self.h), interpolation=cv2.INTER_AREA)
        move = np.zeros(self.v.shape)
        p = self._features(self.prev) if self.prev is not None else None
        if p is not None and len(p) >= 8:
            q, s, _ = cv2.calcOpticalFlowPyrLK(self.prev, g, p, None, **LK)
            b, _, _ = cv2.calcOpticalFlowPyrLK(g, self.prev, q, None, **LK)
            ok = (np.linalg.norm(b - p, axis=2)[:, 0] < 0.6) & (s[:, 0] == 1)
            p, q = p[ok, 0], q[ok, 0]
            hom = cv2.findHomography(p, q, cv2.RANSAC, 3.0)[0] if len(p) >= 8 else None
            if hom is not None:
                res = q - cv2.perspectiveTransform(p[None], hom)[0]
                keep = np.linalg.norm(res, axis=1) < 6
                p, res = p[keep], res[keep]
                flat = self.v.reshape(1, -1, 2)
                base = (cv2.perspectiveTransform(flat, hom)[0] - flat[0]).reshape(self.v.shape)
                add = np.zeros(self.v.shape)
                for r in range(self.v.shape[0]):
                    for c in range(self.v.shape[1]):
                        d = np.linalg.norm(p - self.v[r, c], axis=1)
                        idx = np.argsort(d)[:40]
                        idx = idx[d[idx] < 260]
                        if len(idx) > 5:
                            add[r, c] = np.median(res[idx], 0)
                move = base + _median3(add)
        self.prev = g
        self.moves.append(move / self.scale)

    def path(self):
        return np.cumsum(np.array(self.moves), axis=0)


class Warper:
    def __init__(self, w, h, zoom):
        x, y = np.meshgrid(np.arange(w, dtype=np.float32), np.arange(h, dtype=np.float32))
        self.x = ((x - w / 2) / zoom + w / 2).astype(np.float32)
        self.y = ((y - h / 2) / zoom + h / 2).astype(np.float32)
        self.size = (w, h)

    def __call__(self, frame, corr):
        field = cv2.resize(corr.astype(np.float32), self.size, interpolation=cv2.INTER_CUBIC)
        d = cv2.remap(field, self.x, self.y, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
        return cv2.remap(frame, self.x - d[..., 0], self.y - d[..., 1], cv2.INTER_CUBIC,
                         borderMode=cv2.BORDER_REFLECT)


def stabilize(open_frames, write, fps=30.0, passes=1, zoom=1.18, progress=lambda f, t: None):
    """open_frames() mengembalikan iterator frame BGR dari awal. write(frame, index) menyimpan hasil.
    Frame tidak ditumpuk di memori, jadi aman untuk HP."""
    sigma = 22.0 * fps / 30.0
    steps = passes + 2
    motion = None
    count = 0
    for frame in open_frames():
        if motion is None:
            h, w = frame.shape[:2]
            motion = Motion(w, h)
        motion.push(frame)
        count += 1
        if count % 10 == 0:
            progress(min(0.99, count / (fps * 20)) / steps, "Membaca gerak: frame %d" % count)
    if count < 3:
        raise ValueError("Video tidak bisa dibaca")
    warp = Warper(w, h, zoom)
    total = _gauss(_smooth_corr(motion.path(), sigma), 0.6)
    for p in range(passes):
        again = Motion(w, h)
        for i, frame in enumerate(open_frames()):
            if i >= count:
                break
            again.push(warp(frame, total[i]))
            if i % 10 == 0:
                progress((1 + p + i / count) / steps, "Menyempurnakan: %d%%" % (100 * i / count))
        extra = _gauss(_smooth_corr(again.path(), sigma), 0.5)
        total[:len(extra)] += extra / zoom
    for i, frame in enumerate(open_frames()):
        if i >= count:
            break
        out = warp(frame, total[i])
        out = cv2.addWeighted(out, 1.35, cv2.GaussianBlur(out, (0, 0), 1.2), -0.35, 0)
        write(out, i)
        if i % 10 == 0:
            progress((1 + passes + i / count) / steps, "Menyimpan: %d%%" % (100 * i / count))
    progress(1.0, "Selesai")
