"""SWAT officer skin (64x64 player layout): helmet with goggles, balaclava, plate carrier, black fatigues, gloves, boots."""
import random
from PIL import Image
r = random.Random(3)
im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))


def rect(x, y, w, h, col, amp=6):
    for j in range(h):
        for i in range(w):
            n = r.randint(-amp, amp)
            im.putpixel((x + i, y + j), tuple(max(0, min(255, c + n)) for c in col) + (255,))


def px(x, y, col):
    im.putpixel((x, y), col + (255,))


BLACK = (28, 29, 33)
FAB = (36, 38, 44)
VEST = (44, 52, 66)
POUCH = (36, 43, 55)
SKIN = (196, 150, 120)
HELM = (30, 32, 36)
BOOT = (18, 18, 20)
GLOVE = (22, 22, 24)

# head: balaclava with an eye slot
for (x, y) in [(8, 0), (16, 0), (0, 8), (8, 8), (16, 8), (24, 8)]:
    rect(x, y, 8, 8, BLACK, 4)
rect(9, 11, 6, 2, SKIN, 6)
px(10, 11, (40, 40, 40)); px(13, 11, (40, 40, 40))
# hat layer: helmet (top and upper sides) with goggles on the front
for (x, y) in [(40, 0), (48, 0)]:
    rect(x, y, 8, 8, HELM, 4)
for (x, y) in [(32, 8), (40, 8), (48, 8), (56, 8)]:
    rect(x, y, 8, 3, HELM, 4)
for i in range(8):
    px(40 + i, 11, (60, 60, 64))  # goggle strap / brim
rect(41, 10, 6, 2, (20, 30, 36), 3)
px(42, 10, (140, 180, 200)); px(45, 10, (140, 180, 200))
# torso: fatigues under a plate carrier with pouches and a white SWAT band
for (x, y, w, h) in [(20, 16, 8, 4), (28, 16, 8, 4), (16, 20, 4, 12), (28, 20, 4, 12)]:
    rect(x, y, w, h, FAB)
rect(20, 20, 8, 12, VEST)          # front
rect(32, 20, 8, 12, VEST)          # back
for x in (20, 23, 25):
    rect(x, 26, 2, 3, POUCH, 3)
rect(20, 30, 8, 2, BLACK, 3)       # belt
rect(32, 22, 8, 3, (210, 210, 205), 3)  # white SWAT band on the back
for i in range(8):
    if i % 2:
        px(32 + i, 23, (30, 30, 30))
rect(21, 21, 3, 1, (200, 200, 195), 2)  # chest patch
# arms (right: 40,16 ; left: 32,48)
for base in ((40, 16), (32, 48)):
    bx, by = base
    rect(bx + 4, by, 4, 4, FAB); rect(bx + 8, by, 4, 4, GLOVE)
    for k in range(4):
        rect(bx + 4 * k, by + 4, 4, 9, FAB)
        rect(bx + 4 * k, by + 13, 4, 3, GLOVE, 3)
        rect(bx + 4 * k, by + 5, 4, 1, (52, 54, 60), 3)  # sleeve fold
# legs (right: 0,16 ; left: 16,48)
for base in ((0, 16), (16, 48)):
    bx, by = base
    rect(bx + 4, by, 4, 4, FAB); rect(bx + 8, by, 4, 4, BOOT)
    for k in range(4):
        rect(bx + 4 * k, by + 4, 4, 8, (32, 35, 42))
        rect(bx + 4 * k, by + 12, 4, 4, BOOT, 3)
    rect(bx + 4, by + 9, 4, 2, (24, 24, 26), 2)  # knee pad
im.save("src/main/resources/assets/cataclysmx/textures/entity/swat.png")
print("ok")
