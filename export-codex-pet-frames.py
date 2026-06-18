from pathlib import Path

from PIL import Image


ROOT = Path(__file__).resolve().parent
SPRITESHEET_PATH = ROOT / "spritesheet.webp"
OUTPUT_ROOT = ROOT / "single-cat-frames"

FRAME_COLS = 8
FRAME_ROWS = 9
BACKGROUND_THRESHOLD = 18

ROW_NAMES = {
    0: "idle",
    1: "running-right",
    2: "running-left",
    3: "waving",
    4: "jumping",
    5: "failed",
    6: "waiting",
    7: "running",
    8: "review",
}


def make_black_background_transparent(image):
    image = image.convert("RGBA")
    pixels = image.load()
    for y in range(image.height):
        for x in range(image.width):
            r, g, b, a = pixels[x, y]
            if a == 0 or (r <= BACKGROUND_THRESHOLD and g <= BACKGROUND_THRESHOLD and b <= BACKGROUND_THRESHOLD):
                pixels[x, y] = (0, 0, 0, 0)
    return image


def main():
    sheet = Image.open(SPRITESHEET_PATH).convert("RGBA")
    frame_width = sheet.width // FRAME_COLS
    frame_height = sheet.height // FRAME_ROWS

    if frame_width <= 0 or frame_height <= 0:
        raise RuntimeError(f"Invalid spritesheet size: {sheet.width}x{sheet.height}")

    OUTPUT_ROOT.mkdir(exist_ok=True)

    count = 0
    for row in range(FRAME_ROWS):
        state_name = ROW_NAMES.get(row, f"row-{row}")
        state_dir = OUTPUT_ROOT / f"{row:02d}-{state_name}"
        state_dir.mkdir(exist_ok=True)

        for col in range(FRAME_COLS):
            box = (
                col * frame_width,
                row * frame_height,
                (col + 1) * frame_width,
                (row + 1) * frame_height,
            )
            frame = make_black_background_transparent(sheet.crop(box))
            frame.save(state_dir / f"{state_name}-{col:02d}.png")
            count += 1

    print(f"Exported {count} frames to {OUTPUT_ROOT}")
    print(f"Frame size: {frame_width}x{frame_height}")


if __name__ == "__main__":
    main()
