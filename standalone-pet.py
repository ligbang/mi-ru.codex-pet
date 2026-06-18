import ctypes
import json
import queue
import random
import sys
import threading
import time
import traceback
from pathlib import Path

from PIL import Image, ImageChops
from PySide6.QtCore import QPoint, Qt, QTimer
from PySide6.QtGui import QAction, QImage, QPixmap
from PySide6.QtWidgets import QApplication, QLabel, QMenu, QWidget


ROOT = Path(sys.executable).resolve().parent if getattr(sys, "frozen", False) else Path(__file__).resolve().parent
CONFIG_PATH = ROOT / "pet-window.json"
PETS_DIR = ROOT / "pets"
SPRITESHEET_PATH = ROOT / "spritesheet.webp"
LOG_PATH = ROOT / "MiruPet.log"

PET_WIDTH = 224
MOVE_STEP = 40
FRAME_COLS = 8
FRAME_ROWS = 9
BACKGROUND_THRESHOLD = 18
AUTO_MIN_DELAY_MS = 3000
AUTO_RANDOM_DELAY_MS = 5000
MANUAL_PAUSE_MS = 3000
IDLE_SEQUENCE = [
    (0, 0, 280),
    (0, 1, 110),
    (0, 2, 110),
    (0, 3, 140),
    (0, 4, 140),
    (0, 5, 320),
]
STATE_SEQUENCES = {
    "idle": IDLE_SEQUENCE,
    "running-right": [(1, col, 120 if col < 7 else 220) for col in range(8)],
    "running-left": [(2, col, 120 if col < 7 else 220) for col in range(8)],
    "waving": [(3, col, 140 if col < 3 else 280) for col in range(4)],
    "jumping": [(4, col, 140 if col < 4 else 280) for col in range(5)],
    "failed": [(5, col, 140 if col < 7 else 240) for col in range(8)],
    "waiting": [(6, col, 150 if col < 5 else 260) for col in range(6)],
    "running": [(7, col, 120 if col < 5 else 220) for col in range(6)],
    "review": [(8, col, 150 if col < 5 else 280) for col in range(6)],
}

HOTKEY_LEFT = 1
HOTKEY_RIGHT = 2
HOTKEY_IDLE = 3
HOTKEY_WAVING = 4
HOTKEY_JUMPING = 5
HOTKEY_WAITING = 6
HOTKEY_RUNNING = 7
HOTKEY_FAILED = 8
HOTKEY_REVIEW = 9
HOTKEY_NEXT_PET = 10
WM_HOTKEY = 0x0312
MOD_ALT = 0x0001
MOD_CONTROL = 0x0002
VK_0 = 0x30
VK_1 = 0x31
VK_2 = 0x32
VK_3 = 0x33
VK_4 = 0x34
VK_5 = 0x35
VK_6 = 0x36
VK_7 = 0x37
VK_8 = 0x38
VK_9 = 0x39

HOTKEYS = {
    HOTKEY_LEFT: (MOD_CONTROL | MOD_ALT, VK_1),
    HOTKEY_RIGHT: (MOD_CONTROL | MOD_ALT, VK_2),
    HOTKEY_IDLE: (MOD_CONTROL | MOD_ALT, VK_3),
    HOTKEY_WAVING: (MOD_CONTROL | MOD_ALT, VK_4),
    HOTKEY_JUMPING: (MOD_CONTROL | MOD_ALT, VK_5),
    HOTKEY_WAITING: (MOD_CONTROL | MOD_ALT, VK_6),
    HOTKEY_RUNNING: (MOD_CONTROL | MOD_ALT, VK_7),
    HOTKEY_FAILED: (MOD_CONTROL | MOD_ALT, VK_8),
    HOTKEY_REVIEW: (MOD_CONTROL | MOD_ALT, VK_9),
    HOTKEY_NEXT_PET: (MOD_CONTROL | MOD_ALT, VK_0),
}


class MSG(ctypes.Structure):
    _fields_ = [
        ("hwnd", ctypes.c_void_p),
        ("message", ctypes.c_uint),
        ("wParam", ctypes.c_void_p),
        ("lParam", ctypes.c_void_p),
        ("time", ctypes.c_uint),
        ("pt_x", ctypes.c_long),
        ("pt_y", ctypes.c_long),
    ]


user32 = ctypes.windll.user32


def write_log(message):
    try:
        with LOG_PATH.open("a", encoding="utf-8") as log:
            log.write(f"{time.strftime('%Y-%m-%d %H:%M:%S')} {message}\n")
    except Exception:
        pass


def load_config():
    default = {"x": 200, "y": 500, "pet": None}
    if not CONFIG_PATH.exists():
        return default

    try:
        data = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
        return {
            "x": int(data.get("x", default["x"])),
            "y": int(data.get("y", default["y"])),
            "pet": data.get("pet"),
        }
    except Exception:
        return default


def save_config(x, y, pet=None):
    CONFIG_PATH.write_text(json.dumps({"x": int(x), "y": int(y), "pet": pet}, indent=2), encoding="utf-8")


def discover_pets():
    pets = []

    if PETS_DIR.exists():
        for pet_json in sorted(PETS_DIR.glob("*.codex-pet/pet.json")):
            try:
                data = json.loads(pet_json.read_text(encoding="utf-8"))
            except Exception:
                continue

            spritesheet_path = pet_json.parent / data.get("spritesheetPath", "spritesheet.webp")
            if not spritesheet_path.exists():
                continue

            pets.append({
                "key": pet_json.parent.name,
                "display_name": data.get("displayName") or data.get("id") or pet_json.parent.name,
                "path": spritesheet_path,
            })

    if not pets and SPRITESHEET_PATH.exists():
        pets.append({
            "key": "local",
            "display_name": "Local spritesheet",
            "path": SPRITESHEET_PATH,
        })

    return pets


def make_black_background_transparent(image):
    image = image.convert("RGBA")
    pixels = image.load()
    for y in range(image.height):
        for x in range(image.width):
            r, g, b, a = pixels[x, y]
            if a == 0 or (r <= BACKGROUND_THRESHOLD and g <= BACKGROUND_THRESHOLD and b <= BACKGROUND_THRESHOLD):
                pixels[x, y] = (0, 0, 0, 0)
    return image


def clean_existing_alpha(image):
    image = image.convert("RGBA")
    data = bytearray(image.tobytes())
    for index in range(0, len(data), 4):
        if data[index + 3] == 0:
            data[index] = 0
            data[index + 1] = 0
            data[index + 2] = 0
    return Image.frombytes("RGBA", image.size, bytes(data))


def prepare_frame(image):
    image = image.convert("RGBA")
    alpha_min, alpha_max = image.getchannel("A").getextrema()
    if alpha_min < 255 or alpha_max < 255:
        return clean_existing_alpha(image)
    return make_black_background_transparent(image)


def resize_rgba_clean(image, target_size):
    image = image.convert("RGBA")
    red, green, blue, alpha = image.split()
    premultiplied = Image.merge("RGBA", (
        ImageChops.multiply(red, alpha),
        ImageChops.multiply(green, alpha),
        ImageChops.multiply(blue, alpha),
        alpha,
    ))
    resized = premultiplied.resize(target_size, Image.Resampling.LANCZOS)
    data = bytearray(resized.tobytes())

    for index in range(0, len(data), 4):
        alpha_value = data[index + 3]
        if alpha_value == 0:
            data[index] = 0
            data[index + 1] = 0
            data[index + 2] = 0
            continue

        data[index] = min(255, data[index] * 255 // alpha_value)
        data[index + 1] = min(255, data[index + 1] * 255 // alpha_value)
        data[index + 2] = min(255, data[index + 2] * 255 // alpha_value)

    return Image.frombytes("RGBA", resized.size, bytes(data))


def image_to_pixmap(image):
    image = image.convert("RGBA")
    qimage = QImage(
        image.tobytes("raw", "RGBA"),
        image.width,
        image.height,
        image.width * 4,
        QImage.Format.Format_RGBA8888,
    )
    return QPixmap.fromImage(qimage.copy())


def load_frames(spritesheet_path):
    sheet = Image.open(spritesheet_path).convert("RGBA")
    frame_width = sheet.width // FRAME_COLS
    frame_height = sheet.height // FRAME_ROWS
    if frame_width <= 0 or frame_height <= 0:
        raise RuntimeError("Invalid spritesheet dimensions")

    target_size = (PET_WIDTH, round(PET_WIDTH * frame_height / frame_width))
    frames = {}
    for row in range(FRAME_ROWS):
        for col in range(FRAME_COLS):
            box = (
                col * frame_width,
                row * frame_height,
                (col + 1) * frame_width,
                (row + 1) * frame_height,
            )
            frame = prepare_frame(sheet.crop(box))
            frames[(row, col)] = image_to_pixmap(resize_rgba_clean(frame, target_size))

    return frames


class DesktopPet(QWidget):
    def __init__(self):
        super().__init__(
            None,
            Qt.WindowType.FramelessWindowHint
            | Qt.WindowType.WindowStaysOnTopHint
            | Qt.WindowType.Tool,
        )
        self.setAttribute(Qt.WidgetAttribute.WA_TranslucentBackground, True)
        self.setAttribute(Qt.WidgetAttribute.WA_NoSystemBackground, True)

        self.config = load_config()
        self.pets = discover_pets()
        if not self.pets:
            raise RuntimeError("No pet packages found. Put .codex-pet folders under ./pets.")
        self.pet_by_key = {pet["key"]: pet for pet in self.pets}
        self.active_pet_key = self.config.get("pet") if self.config.get("pet") in self.pet_by_key else self.pets[0]["key"]
        self.frames = load_frames(self.pet_by_key[self.active_pet_key]["path"])
        self.frame_index = 0
        self.state = "idle"
        self.state_until = 0
        self.drag_start = None
        self.events = queue.Queue()
        self.next_auto_action_at = time.monotonic() + 1.0

        self.image_label = QLabel(self)
        self.image_label.setAttribute(Qt.WidgetAttribute.WA_TranslucentBackground, True)
        self.image_label.setStyleSheet("background: transparent;")

        self.menu = QMenu(self)
        self.pet_menu = QMenu("Pets    Ctrl+Alt+0", self.menu)
        for pet in self.pets:
            self.add_menu_action(self.pet_menu, pet["display_name"], lambda checked=False, key=pet["key"]: self.select_pet(key))
        self.menu.addMenu(self.pet_menu)
        self.menu.addSeparator()
        self.add_menu_action(self.menu, "Move Left    Ctrl+Alt+1", lambda: self.move_pet(-MOVE_STEP))
        self.add_menu_action(self.menu, "Move Right   Ctrl+Alt+2", lambda: self.move_pet(MOVE_STEP))
        self.menu.addSeparator()
        self.add_menu_action(self.menu, "Idle         Ctrl+Alt+3", lambda: self.trigger_state("idle"))
        self.add_menu_action(self.menu, "Wave         Ctrl+Alt+4", lambda: self.trigger_state("waving", duration_ms=1400))
        self.add_menu_action(self.menu, "Jump         Ctrl+Alt+5", lambda: self.trigger_state("jumping", duration_ms=1400))
        self.add_menu_action(self.menu, "Wait         Ctrl+Alt+6", lambda: self.trigger_state("waiting", duration_ms=1800))
        self.add_menu_action(self.menu, "Run          Ctrl+Alt+7", lambda: self.trigger_state("running", duration_ms=1800))
        self.add_menu_action(self.menu, "Failed       Ctrl+Alt+8", lambda: self.trigger_state("failed", duration_ms=1800))
        self.add_menu_action(self.menu, "Review       Ctrl+Alt+9", lambda: self.trigger_state("review", duration_ms=1800))
        self.menu.addSeparator()
        self.add_menu_action(self.menu, "Exit", self.exit)

        self.animation_timer = QTimer(self)
        self.animation_timer.setSingleShot(True)
        self.animation_timer.timeout.connect(self.animate)
        self.event_timer = QTimer(self)
        self.event_timer.timeout.connect(self.poll_events)
        self.event_timer.start(50)

        start_x, start_y = self.clamp_to_visible_screen(self.config["x"], self.config["y"])
        self.set_position(start_x, start_y)
        self.animate()
        self.hotkey_thread = threading.Thread(target=self.hotkey_loop, daemon=True)
        self.hotkey_thread.start()

    def add_menu_action(self, menu, label, callback):
        action = QAction(label, self)
        action.triggered.connect(lambda checked=False, cb=callback: cb())
        menu.addAction(action)
        return action

    def current_xy(self):
        position = self.pos()
        return position.x(), position.y()

    def set_position(self, x, y):
        QWidget.move(self, int(x), int(y))

    def clamp_to_visible_screen(self, x, y):
        frame_size = self.frames[(0, 0)].size()
        width = frame_size.width()
        height = frame_size.height()
        center = QPoint(int(x + width / 2), int(y + height / 2))

        for screen in QApplication.screens():
            if screen.availableGeometry().contains(center):
                return int(x), int(y)

        screen = QApplication.primaryScreen()
        if screen is None:
            return int(x), int(y)

        geometry = screen.availableGeometry()
        max_x = geometry.right() - width
        max_y = geometry.bottom() - height
        clamped_x = min(max(int(x), geometry.left()), max_x)
        clamped_y = min(max(int(y), geometry.top()), max_y)
        return int(clamped_x), int(clamped_y)

    def move_pet(self, dx):
        self.pause_auto_actions()
        x, y = self.current_xy()
        self.set_state("running-right" if dx >= 0 else "running-left", duration_ms=700)
        self.set_position(x + dx, y)
        save_config(x + dx, y, self.active_pet_key)

    def select_pet(self, pet_key):
        self.pause_auto_actions()
        if pet_key not in self.pet_by_key or pet_key == self.active_pet_key:
            return
        self.active_pet_key = pet_key
        self.frames = load_frames(self.pet_by_key[pet_key]["path"])
        self.frame_index = 0
        self.set_state("idle")
        x, y = self.current_xy()
        save_config(x, y, self.active_pet_key)

    def next_pet(self):
        self.pause_auto_actions()
        if len(self.pets) <= 1:
            return
        keys = [pet["key"] for pet in self.pets]
        current_index = keys.index(self.active_pet_key) if self.active_pet_key in keys else 0
        self.select_pet(keys[(current_index + 1) % len(keys)])

    def set_state(self, state, duration_ms=None):
        if self.state != state:
            self.frame_index = 0
        self.state = state
        self.state_until = time.monotonic() + duration_ms / 1000 if duration_ms is not None else 0

    def trigger_state(self, state, duration_ms=None):
        self.pause_auto_actions()
        self.set_state(state, duration_ms=duration_ms)

    def pause_auto_actions(self):
        self.next_auto_action_at = time.monotonic() + MANUAL_PAUSE_MS / 1000

    def schedule_next_auto_action(self):
        delay_ms = AUTO_MIN_DELAY_MS + random.randint(0, AUTO_RANDOM_DELAY_MS)
        self.next_auto_action_at = time.monotonic() + delay_ms / 1000

    def update_auto_action(self):
        if self.drag_start is not None or time.monotonic() < self.next_auto_action_at:
            return

        action = random.randint(0, 11)
        if action <= 2:
            self.move_pet(-MOVE_STEP)
        elif action <= 5:
            self.move_pet(MOVE_STEP)
        else:
            state, duration_ms = random.choice([
                ("waving", 1400),
                ("jumping", 1400),
                ("waiting", 1800),
                ("running", 1800),
                ("failed", 1800),
                ("review", 1800),
                ("idle", None),
            ])
            self.set_state(state, duration_ms=duration_ms)

        self.schedule_next_auto_action()

    def animate(self):
        self.update_auto_action()

        if self.state != "idle" and self.state_until and time.monotonic() >= self.state_until:
            self.set_state("idle")

        sequence = STATE_SEQUENCES.get(self.state, IDLE_SEQUENCE)
        row, col, duration_ms = sequence[self.frame_index % len(sequence)]
        frame = self.frames[(row, col)]
        self.image_label.setPixmap(frame)
        self.image_label.resize(frame.size())
        self.resize(frame.size())
        self.frame_index += 1
        self.animation_timer.start(duration_ms)

    def mousePressEvent(self, event):
        if event.button() == Qt.MouseButton.LeftButton:
            self.pause_auto_actions()
            self.drag_start = event.globalPosition().toPoint() - self.frameGeometry().topLeft()
            event.accept()
        elif event.button() == Qt.MouseButton.RightButton:
            self.show_menu(event.globalPosition().toPoint())
            event.accept()

    def mouseMoveEvent(self, event):
        if self.drag_start is None:
            return
        next_position = event.globalPosition().toPoint() - self.drag_start
        self.set_position(next_position.x(), next_position.y())
        event.accept()

    def mouseReleaseEvent(self, event):
        if event.button() != Qt.MouseButton.LeftButton:
            return
        self.drag_start = None
        self.pause_auto_actions()
        x, y = self.current_xy()
        save_config(x, y, self.active_pet_key)
        event.accept()

    def contextMenuEvent(self, event):
        self.show_menu(event.globalPos())

    def show_menu(self, global_position: QPoint):
        self.menu.popup(global_position)

    def poll_events(self):
        while True:
            try:
                event = self.events.get_nowait()
            except queue.Empty:
                break

            if event == HOTKEY_LEFT:
                self.move_pet(-MOVE_STEP)
            elif event == HOTKEY_RIGHT:
                self.move_pet(MOVE_STEP)
            elif event == HOTKEY_IDLE:
                self.trigger_state("idle")
            elif event == HOTKEY_WAVING:
                self.trigger_state("waving", duration_ms=1400)
            elif event == HOTKEY_JUMPING:
                self.trigger_state("jumping", duration_ms=1400)
            elif event == HOTKEY_WAITING:
                self.trigger_state("waiting", duration_ms=1800)
            elif event == HOTKEY_RUNNING:
                self.trigger_state("running", duration_ms=1800)
            elif event == HOTKEY_FAILED:
                self.trigger_state("failed", duration_ms=1800)
            elif event == HOTKEY_REVIEW:
                self.trigger_state("review", duration_ms=1800)
            elif event == HOTKEY_NEXT_PET:
                self.next_pet()

    def hotkey_loop(self):
        for hotkey_id, (modifiers, virtual_key) in HOTKEYS.items():
            user32.RegisterHotKey(None, hotkey_id, modifiers, virtual_key)

        msg = MSG()
        while user32.GetMessageW(ctypes.byref(msg), None, 0, 0) != 0:
            if msg.message == WM_HOTKEY:
                self.events.put(int(msg.wParam))

        for hotkey_id in HOTKEYS:
            user32.UnregisterHotKey(None, hotkey_id)

    def exit(self):
        x, y = self.current_xy()
        save_config(x, y, self.active_pet_key)
        for hotkey_id in HOTKEYS:
            user32.UnregisterHotKey(None, hotkey_id)
        QApplication.quit()


if __name__ == "__main__":
    try:
        write_log("starting")
        app = QApplication(sys.argv)
        pet = DesktopPet()
        pet.show()
        write_log("started")
        sys.exit(app.exec())
    except Exception:
        write_log(traceback.format_exc())
        raise
