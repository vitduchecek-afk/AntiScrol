"""Joins the screenshots in a folder into small sheets and prints them to the log as base64."""
import base64
import io
import pathlib
import sys

from PIL import Image

files = sorted(pathlib.Path(sys.argv[1]).glob("*.png"))
for start in range(0, len(files), 8):
    shots = []
    for file in files[start:start + 8]:
        try:
            shots.append(Image.open(file).convert("RGB"))
        except OSError:
            print("unreadable:", file.name)
            continue
        shots[-1].thumbnail((400, 800))
        print("SHOT", file.name)
    if not shots:
        continue
    sheet = Image.new("RGB", (sum(s.width + 8 for s in shots), max(s.height for s in shots)), "magenta")
    x = 0
    for shot in shots:
        sheet.paste(shot, (x, 0))
        x += shot.width + 8
    data = io.BytesIO()
    sheet.save(data, "JPEG", quality=70)
    print(f"SHEET {start // 8}")
    text = base64.b64encode(data.getvalue()).decode()
    for i in range(0, len(text), 4000):
        print("B64", text[i:i + 4000])
    print("ENDSHEET")
