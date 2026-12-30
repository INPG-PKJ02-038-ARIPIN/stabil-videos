"""Jembatan antara codec Android (Java) dan inti stabilizer (Python)."""
import cv2
import numpy as np
from java import jclass

from stabil import stabilize

Decoder = jclass("com.lukris.stabil.Decoder")


def run(context, uri, encoder, w, h, fps, listener):
    times = {}

    def frames():
        d = Decoder(context, uri)
        try:
            i = 0
            while True:
                data = d.read()
                if data is None:
                    break
                times[i] = d.timeUs()
                i += 1
                yuv = np.frombuffer(bytes(data), np.uint8).reshape(h * 3 // 2, w)
                yield cv2.cvtColor(yuv, cv2.COLOR_YUV2BGR_I420)
        finally:
            d.close()

    def write(frame, i):
        encoder.write(cv2.cvtColor(frame, cv2.COLOR_BGR2YUV_I420).tobytes(), times[i])

    stabilize(frames, write, fps=fps, passes=1,
              progress=lambda f, t: listener.progress(int(f * 100), t))
