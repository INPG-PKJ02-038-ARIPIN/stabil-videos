"""Aplikasi PC: pilih video, otomatis diproses. Bisa juga: seret file ke EXE, atau `app.py masuk.mp4 keluar.mp4`."""
import os
import subprocess
import sys
import threading

import cv2
import imageio_ffmpeg

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "core"))
from stabil import stabilize  # noqa: E402


def process(src, dst, progress=lambda f, t: None):
    cap = cv2.VideoCapture(src)
    fps = cap.get(cv2.CAP_PROP_FPS) or 30.0
    cap.release()
    proc = [None]

    def frames():
        c = cv2.VideoCapture(src)
        while True:
            ok, f = c.read()
            if not ok:
                break
            yield f[: f.shape[0] // 2 * 2, : f.shape[1] // 2 * 2]
        c.release()

    def write(frame, i):
        if proc[0] is None:
            h, w = frame.shape[:2]
            cmd = [imageio_ffmpeg.get_ffmpeg_exe(), "-y", "-loglevel", "error",
                   "-f", "rawvideo", "-pix_fmt", "bgr24", "-s", "%dx%d" % (w, h), "-r", str(fps), "-i", "-",
                   "-i", src, "-map", "0:v:0", "-map", "1:a:0?", "-c:v", "libx264", "-crf", "18",
                   "-preset", "medium", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest",
                   "-movflags", "+faststart", dst]
            proc[0] = subprocess.Popen(cmd, stdin=subprocess.PIPE,
                                       creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        proc[0].stdin.write(frame.tobytes())

    stabilize(frames, write, fps=fps, passes=2, progress=progress)
    proc[0].stdin.close()
    if proc[0].wait() != 0:
        raise RuntimeError("FFmpeg gagal menyimpan video")


def output_name(src):
    return os.path.splitext(src)[0] + "_stabil.mp4"


def gui(first=None):
    import tkinter as tk
    from tkinter import filedialog, ttk

    root = tk.Tk()
    root.title("Stabilizer Video")
    root.geometry("460x170")
    state = {"f": 0.0, "t": "Pilih video. Proses berjalan otomatis.", "busy": False}
    label = tk.Label(root, text=state["t"], wraplength=430)
    label.pack(pady=14)
    bar = ttk.Progressbar(root, length=420, maximum=1.0)
    bar.pack()

    def run(src):
        def job():
            try:
                process(src, output_name(src), lambda f, t: state.update(f=f, t=t))
                state.update(f=1.0, t="Selesai: " + output_name(src))
            except Exception as e:
                state.update(t="Gagal: %s" % e)
            state["busy"] = False

        state.update(busy=True, f=0.0, t="Memulai...")
        threading.Thread(target=job, daemon=True).start()

    def pick():
        src = filedialog.askopenfilename(filetypes=[("Video", "*.mp4 *.mov *.mkv *.avi *.webm"), ("Semua", "*.*")])
        if src:
            run(src)

    button = tk.Button(root, text="Pilih video", command=pick, width=18)
    button.pack(pady=16)

    def tick():
        label.config(text=state["t"])
        bar["value"] = state["f"]
        button.config(state="disabled" if state["busy"] else "normal")
        root.after(200, tick)

    tick()
    if first:
        run(first)
    root.mainloop()


if __name__ == "__main__":
    args = sys.argv[1:]
    if len(args) == 2:
        process(args[0], args[1], lambda f, t: print("%3d%% %s" % (f * 100, t), flush=True))
    else:
        gui(args[0] if args else None)
