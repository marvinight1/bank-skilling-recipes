from PIL import Image, ImageDraw, ImageFont

W, H = 48, 72
OUT = (0, 0, 0, 255)

def canvas():
    return Image.new("RGBA", (W, H), (0, 0, 0, 0))

def outline(img):
    """OSRS-style 1px black outline around every opaque pixel."""
    px = img.load()
    out = img.copy()
    op = out.load()
    for y in range(H):
        for x in range(W):
            if px[x, y][3] == 0:
                for dx, dy in ((1,0),(-1,0),(0,1),(0,-1)):
                    nx, ny = x+dx, y+dy
                    if 0 <= nx < W and 0 <= ny < H and px[nx, ny][3] > 0 and px[nx, ny][:3] != (0,0,0):
                        op[x, y] = OUT
                        break
    return out

def potion(d, x, y, liquid, dark, light):
    # neck + cork
    d.rectangle([x+6, y, x+11, y+3], fill=(150, 104, 56, 255))
    d.rectangle([x+7, y, x+10, y+1], fill=(190, 140, 80, 255))
    d.rectangle([x+5, y+4, x+12, y+8], fill=(200, 210, 215, 200))
    # body
    d.ellipse([x, y+7, x+17, y+26], fill=(200, 210, 215, 210))
    d.chord([x+1, y+8, x+16, y+25], 20, 160, fill=liquid)
    d.chord([x+1, y+8, x+16, y+25], 60, 160, fill=dark)
    d.rectangle([x+3, y+10, x+4, y+14], fill=(255, 255, 255, 230))
    d.point((x+5, y+11), fill=light)

def leaf(d, x, y, c1, c2):
    d.polygon([(x, y+16), (x+6, y+2), (x+14, y), (x+12, y+9), (x+4, y+17)], fill=c1)
    d.line([(x+1, y+16), (x+12, y+2)], fill=c2, width=1)
    for i in range(3):
        d.line([(x+4+3*i, y+12-4*i), (x+8+3*i, y+13-4*i)], fill=c2)

def coin_stack(d, x, y):
    for i in range(3):
        d.ellipse([x, y-i*3, x+12, y+5-i*3], fill=(230, 190, 40, 255))
        d.ellipse([x+2, y-i*3+1, x+10, y+3-i*3], fill=(250, 220, 90, 255))

def sample_a():
    """Potion + herb: what you can make."""
    img = canvas(); d = ImageDraw.Draw(img)
    leaf(d, 4, 30, (60, 150, 40, 255), (30, 90, 20, 255))
    potion(d, 22, 22, (60, 200, 90, 255), (30, 130, 60, 255), (180, 255, 200, 255))
    # sparkle
    for (sx, sy) in [(40, 18)]:
        d.line([(sx-3, sy), (sx+3, sy)], fill=(255, 240, 150, 255)); d.line([(sx, sy-3), (sx, sy+3)], fill=(255, 240, 150, 255))
    return outline(img)

def sample_b():
    """Bank chest with labelled rows: the layout."""
    img = canvas(); d = ImageDraw.Draw(img)
    # chest
    d.rectangle([4, 30, 43, 58], fill=(120, 78, 40, 255))
    d.rectangle([4, 22, 43, 30], fill=(150, 98, 52, 255))
    d.rectangle([4, 29, 43, 31], fill=(70, 70, 75, 255))
    d.rectangle([21, 27, 26, 35], fill=(210, 170, 50, 255))
    d.rectangle([4, 22, 6, 58], fill=(70, 70, 75, 255)); d.rectangle([41, 22, 43, 58], fill=(70, 70, 75, 255))
    # orange bars + item dots spilling above (rows)
    d.rectangle([2, 8, 45, 10], fill=(215, 130, 40, 255))
    for i, c in enumerate([(60, 200, 90), (220, 60, 60), (70, 120, 230), (230, 190, 40)]):
        d.rectangle([4+i*11, 12, 11+i*11, 19], fill=c + (255,))
        d.rectangle([5+i*11, 13, 7+i*11, 14], fill=(255, 255, 255, 200))
    return outline(img)

def sample_c():
    """Recipe scroll: herb -> potion on parchment."""
    img = canvas(); d = ImageDraw.Draw(img)
    d.rectangle([6, 14, 41, 56], fill=(225, 205, 160, 255))
    d.rectangle([3, 11, 44, 16], fill=(200, 175, 125, 255)); d.rectangle([3, 54, 44, 59], fill=(200, 175, 125, 255))
    for yy in (22, 30, 38, 46):
        d.line([(10, yy), (37, yy)], fill=(170, 145, 100, 255))
    leaf(d, 9, 18, (60, 150, 40, 255), (30, 90, 20, 255))
    d.polygon([(25, 26), (30, 29), (25, 32)], fill=(150, 90, 40, 255))
    potion(d, 27, 30, (220, 70, 70, 255), (150, 40, 40, 255), (255, 190, 190, 255))
    return outline(img)

def sample_d():
    """Ring + gem + bars: jewellery & smithing, the 'can make' sparkle."""
    img = canvas(); d = ImageDraw.Draw(img)
    # gold bar
    d.polygon([(4, 46), (14, 40), (30, 44), (20, 50)], fill=(240, 200, 60, 255))
    d.polygon([(4, 46), (20, 50), (20, 54), (4, 50)], fill=(200, 150, 30, 255))
    d.polygon([(20, 50), (30, 44), (30, 48), (20, 54)], fill=(170, 120, 20, 255))
    # ring
    d.ellipse([22, 22, 42, 42], fill=(230, 190, 50, 255)); d.ellipse([26, 26, 38, 38], fill=(0, 0, 0, 0))
    d.ellipse([27, 27, 37, 37], fill=(0, 0, 0, 0))
    # sapphire on ring
    d.polygon([(32, 14), (38, 19), (32, 25), (26, 19)], fill=(50, 90, 220, 255))
    d.polygon([(32, 14), (35, 19), (32, 21), (29, 19)], fill=(130, 170, 255, 255))
    # sparkle
    d.line([(10, 22), (16, 22)], fill=(255, 245, 170, 255)); d.line([(13, 19), (13, 25)], fill=(255, 245, 170, 255))
    return outline(img)

def sample_e():
    """Open bank chest with a potion, herb and ring coming out: bank + recipes."""
    img = canvas(); d = ImageDraw.Draw(img)
    # chest body
    d.rectangle([3, 40, 44, 62], fill=(120, 78, 40, 255))
    d.rectangle([3, 40, 44, 42], fill=(70, 70, 75, 255))
    d.rectangle([3, 40, 5, 62], fill=(70, 70, 75, 255)); d.rectangle([42, 40, 44, 62], fill=(70, 70, 75, 255))
    d.rectangle([20, 44, 27, 51], fill=(210, 170, 50, 255)); d.rectangle([22, 46, 25, 49], fill=(120, 90, 20, 255))
    # open lid (tilted back)
    d.polygon([(3, 40), (8, 30), (49, 30), (44, 40)], fill=(150, 98, 52, 255))
    # contents
    leaf(d, 6, 20, (60, 150, 40, 255), (30, 90, 20, 255))
    potion(d, 16, 10, (60, 200, 90, 255), (30, 130, 60, 255), (180, 255, 200, 255))
    d.ellipse([31, 24, 43, 36], fill=(230, 190, 50, 255)); d.ellipse([34, 27, 40, 33], fill=(0, 0, 0, 0))
    d.polygon([(37, 18), (41, 22), (37, 26), (33, 22)], fill=(50, 90, 220, 255))
    d.line([(40, 8), (44, 8)], fill=(255, 245, 170, 255)); d.line([(42, 6), (42, 10)], fill=(255, 245, 170, 255))
    return outline(img)

def chest(d, top=40):
    d.rectangle([3, top, 44, 62], fill=(120, 78, 40, 255))
    d.rectangle([3, top, 44, top+2], fill=(70, 70, 75, 255))
    d.rectangle([3, top, 5, 62], fill=(70, 70, 75, 255)); d.rectangle([42, top, 44, 62], fill=(70, 70, 75, 255))
    d.rectangle([20, top+4, 27, top+11], fill=(210, 170, 50, 255)); d.rectangle([22, top+6, 25, top+9], fill=(120, 90, 20, 255))
    d.polygon([(3, top), (8, top-10), (49, top-10), (44, top)], fill=(150, 98, 52, 255))

def scroll(d, x, y, w, h):
    d.rectangle([x+2, y+3, x+w-2, y+h-3], fill=(225, 205, 160, 255))
    d.rectangle([x, y, x+w, y+4], fill=(200, 175, 125, 255))
    d.rectangle([x, y+h-4, x+w, y+h], fill=(200, 175, 125, 255))
    for yy in range(y+8, y+h-5, 6):
        d.line([(x+4, yy), (x+w-4, yy)], fill=(170, 145, 100, 255))

def sample_f():
    """Scroll rising out of an open chest, herb -> potion on it."""
    img = canvas(); d = ImageDraw.Draw(img)
    scroll(d, 7, 0, 34, 36)
    leaf(d, 9, 6, (60, 150, 40, 255), (30, 90, 20, 255))
    d.polygon([(23, 12), (27, 15), (23, 18)], fill=(150, 90, 40, 255))
    potion(d, 24, 4, (220, 70, 70, 255), (150, 40, 40, 255), (255, 190, 190, 255))
    chest(d, 44)
    return outline(img)

def sample_g():
    """Open chest; the scroll lies across the front, with a potion and ring beside it."""
    img = canvas(); d = ImageDraw.Draw(img)
    chest(d, 38)
    potion(d, 4, 8, (60, 200, 90, 255), (30, 130, 60, 255), (180, 255, 200, 255))
    d.ellipse([30, 16, 42, 28], fill=(230, 190, 50, 255)); d.ellipse([33, 19, 39, 25], fill=(0, 0, 0, 0))
    d.polygon([(36, 10), (40, 14), (36, 18), (32, 14)], fill=(50, 90, 220, 255))
    scroll(d, 8, 42, 32, 18)
    leaf(d, 11, 44, (60, 150, 40, 255), (30, 90, 20, 255))
    d.polygon([(27, 49), (31, 52), (27, 55)], fill=(150, 90, 40, 255))
    return outline(img)

def sample_h():
    """Big recipe scroll (herb -> potion) with a small open chest in the corner."""
    img = canvas(); d = ImageDraw.Draw(img)
    scroll(d, 2, 6, 38, 48)
    leaf(d, 6, 12, (60, 150, 40, 255), (30, 90, 20, 255))
    d.polygon([(21, 20), (26, 23), (21, 26)], fill=(150, 90, 40, 255))
    potion(d, 22, 15, (220, 70, 70, 255), (150, 40, 40, 255), (255, 190, 190, 255))
    # small chest bottom-right
    d.rectangle([26, 52, 45, 66], fill=(120, 78, 40, 255)); d.rectangle([26, 52, 45, 53], fill=(70, 70, 75, 255))
    d.polygon([(26, 52), (29, 47), (47, 47), (45, 52)], fill=(150, 98, 52, 255))
    d.rectangle([34, 55, 37, 58], fill=(210, 170, 50, 255))
    d.line([(10, 60), (14, 60)], fill=(255, 245, 170, 255)); d.line([(12, 58), (12, 62)], fill=(255, 245, 170, 255))
    return outline(img)

samples = [("C_recipe_scroll", sample_c(), "C: recipe scroll"),
           ("E_open_chest", sample_e(), "E: open chest + recipes"),
           ("F_scroll_from_chest", sample_f(), "F: scroll from chest"),
           ("G_chest_scroll_front", sample_g(), "G: chest, scroll in front"),
           ("H_scroll_small_chest", sample_h(), "H: scroll + small chest")]
for name, img, _ in samples:
    img.save(f"icon_{name}.png")

# Preview sheet: each icon at 4x on an OSRS-brown panel, and at real size
S = 4
sheet = Image.new("RGBA", (len(samples) * (W*S + 40) + 20, H*S + 110), (40, 34, 26, 255))
sd = ImageDraw.Draw(sheet)
for i, (name, img, label) in enumerate(samples):
    x = 20 + i * (W*S + 40)
    sd.rectangle([x-6, 14, x + W*S + 6, 20 + H*S], fill=(62, 53, 41, 255), outline=(90, 78, 60, 255))
    sheet.alpha_composite(img.resize((W*S, H*S), Image.NEAREST), (x, 17))
    sheet.alpha_composite(img, (x + W*S - W, 30 + H*S))
    sd.text((x, 34 + H*S), label, fill=(255, 152, 31, 255))
    sd.text((x, 50 + H*S), "real size ->", fill=(200, 190, 170, 255))
sheet.save("icon_samples_2.png")
print("ok")
