"""Генерация иконок Android из hi-res логотипа (вырезаем эмблему, без текста)."""

from pathlib import Path

from PIL import Image

LOGO = Path(r"D:\DeepSeekHarnessReposotory\Приложение\agent-app\logo_hires.png")
RES = Path(r"D:\DeepSeekHarnessReposotory\Приложение\agent-app\app\src\main\res")

im = Image.open(LOGO).convert("RGBA")
px = im.load()
w, h = im.size


def is_content(x: int, y: int) -> bool:
    r, g, b, a = px[x, y]
    # Ищем именно синие пиксели эмблемы (исключаем бледно-серые линии фона)
    return a > 10 and b > r + 25 and b > 80


# --- найти bbox эмблемы (y 250..620) ---
ys = range(250, 625)
xs = range(0, w)
min_x, max_x, min_y, max_y = w, 0, h, 0
for y in ys:
    for x in xs:
        if is_content(x, y):
            if x < min_x: min_x = x
            if x > max_x: max_x = x
            if y < min_y: min_y = y
            if y > max_y: max_y = y

emblem = im.crop((min_x, min_y, max_x + 1, max_y + 1))
print("emblem bbox:", (min_x, min_y, max_x, max_y), "size:", emblem.size)

# --- иконки: белый квадрат, эмблема по центру ~82% ---
def make_icon(size: int) -> Image.Image:
    canvas = Image.new("RGBA", (size, size), (255, 255, 255, 255))
    target = int(size * 0.84)
    scale = target / max(emblem.width, emblem.height)
    nw, nh = max(1, int(emblem.width * scale)), max(1, int(emblem.height * scale))
    big = emblem.resize((nw, nh), Image.LANCZOS)
    canvas.alpha_composite(big, ((size - nw) // 2, (size - nh) // 2))
    return canvas


densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for name, size in densities.items():
    d = RES / f"mipmap-{name}"
    d.mkdir(parents=True, exist_ok=True)
    make_icon(size).save(d / "ic_launcher.png")
    print(f"mipmap-{name}/ic_launcher.png {size}x{size}")

make_icon(512).save(RES / "mipmap-xxxhdpi" / "ic_launcher_512.png")
print("DONE")
