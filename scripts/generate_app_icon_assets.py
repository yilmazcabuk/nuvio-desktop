from pathlib import Path
import json

from PIL import Image, ImageDraw, ImageFont

from generate_logo_colorways import FONT_REGULAR, THEME_VARIANTS, VARIANTS as COLORWAY_VARIANTS, recolor


ROOT = Path(__file__).resolve().parents[1]
COLORWAYS = ROOT / "asset/Logo Colorways - Black"
COMPOSE_DRAWABLE = ROOT / "composeApp/src/commonMain/composeResources/drawable"
SPLASH_ANIMATION = ROOT / "composeApp/src/commonMain/composeResources/files/splash.json"
PREVIEW_BOARD = ROOT / "build/app-icon-full-catalogue.png"
WORDMARK_SOURCE = COMPOSE_DRAWABLE / "app_logo_wordmark.png"

ALL_VARIANTS = [
    ("original", "01-original-on-black.png", "Original"),
    ("glacier", "02-glacier.png", "Glacier"),
    ("arctic_blue", "03-arctic-blue.png", "Arctic Blue"),
    ("cobalt_pulse", "04-cobalt-pulse.png", "Cobalt Pulse"),
    ("sapphire", "05-sapphire.png", "Sapphire"),
    ("electric_violet", "06-electric-violet.png", "Electric Violet"),
    ("polar_mint", "07-polar-mint.png", "Polar Mint"),
    ("tidal", "08-tidal.png", "Tidal"),
    ("turquoise", "09-turquoise.png", "Turquoise"),
    ("emerald", "10-emerald.png", "Emerald"),
    ("jade", "11-jade.png", "Jade"),
    ("lime_pulse", "12-lime-pulse.png", "Lime Pulse"),
    ("sunset", "13-sunset.png", "Sunset"),
    ("magenta_rush", "14-magenta-rush.png", "Magenta Rush"),
    ("cherry_pop", "15-cherry-pop.png", "Cherry Pop"),
    ("crimson", "16-crimson.png", "Crimson"),
    ("ember_gold", "17-ember-gold.png", "Ember Gold"),
    ("solar", "18-solar.png", "Solar"),
    ("rose_gold", "19-rose-gold.png", "Rose Gold"),
    ("amethyst", "20-amethyst.png", "Amethyst"),
    ("burgundy", "21-burgundy.png", "Burgundy"),
    ("copper", "22-copper.png", "Copper"),
    ("champagne", "23-champagne.png", "Champagne"),
    ("graphite", "24-graphite.png", "Graphite"),
    ("gold", "theme-gold.png", "Gold"),
]

SHORTLIST_KEYS = {
    "original",
    "arctic_blue",
    "emerald",
    "rose_gold",
    "copper",
    "graphite",
    "gold",
}

VARIANTS = [variant for variant in ALL_VARIANTS if variant[0] in SHORTLIST_KEYS]


def resized(image: Image.Image, size: int) -> Image.Image:
    return image.resize((size, size), Image.Resampling.LANCZOS)


def expanded_logo(
    image: Image.Image,
    max_width_ratio: float,
    max_height_ratio: float,
) -> Image.Image:
    rgba = image.convert("RGBA")
    bounds = rgba.getchannel("A").getbbox()
    if bounds is None:
        return rgba
    mark = rgba.crop(bounds)
    scale = min(
        rgba.width * max_width_ratio / mark.width,
        rgba.height * max_height_ratio / mark.height,
    )
    mark = mark.resize(
        (round(mark.width * scale), round(mark.height * scale)),
        Image.Resampling.LANCZOS,
    )
    original_center_x = ((bounds[0] + bounds[2]) / 2) / rgba.width
    original_center_y = ((bounds[1] + bounds[3]) / 2) / rgba.height
    x = round(rgba.width * original_center_x - mark.width / 2)
    y = round(rgba.height * original_center_y - mark.height / 2)
    canvas = Image.new("RGBA", rgba.size, (0, 0, 0, 0))
    canvas.alpha_composite(mark, (x, y))
    return canvas


def on_black(image: Image.Image) -> Image.Image:
    canvas = Image.new("RGBA", image.size, (0, 0, 0, 255))
    canvas.alpha_composite(image)
    return canvas.convert("RGB")


def wordmark_for(image: Image.Image) -> Image.Image:
    base = Image.open(WORDMARK_SOURCE).convert("RGBA")
    bounds = image.getchannel("A").getbbox()
    if bounds is None:
        return base
    mark = image.crop(bounds)
    scale = base.height / mark.height
    mark = mark.resize(
        (round(mark.width * scale), base.height),
        Image.Resampling.LANCZOS,
    )
    canvas = base.copy()
    canvas.paste((0, 0, 0, 0), (0, 0, round(base.height * 1.04), base.height))
    canvas.alpha_composite(mark, (0, 0))
    return canvas


def colorway(key: str) -> dict:
    slug = key.replace("_", "-")
    return next(
        variant
        for variant in COLORWAY_VARIANTS + THEME_VARIANTS
        if variant["slug"] in (slug, f"{slug}-on-black")
    )


def animation_colors(node, found: list) -> list:
    if isinstance(node, dict):
        if node.get("ty") in ("fl", "st"):
            if node["c"].get("a"):
                raise ValueError("animated splash colors are not supported")
            found.append((node["c"]["k"], 0))
        elif node.get("ty") in ("gf", "gs"):
            if node["g"]["k"].get("a"):
                raise ValueError("animated splash gradients are not supported")
            values = node["g"]["k"]["k"]
            found.extend((values, stop * 4 + 1) for stop in range(node["g"]["p"]))
        for value in node.values():
            animation_colors(value, found)
    elif isinstance(node, list):
        for value in node:
            animation_colors(value, found)
    return found


def launch_animation(key: str) -> str:
    animation = json.loads(SPLASH_ANIMATION.read_text(encoding="utf-8"))
    colors = animation_colors(animation, [])
    strip = Image.new("RGBA", (len(colors), 1))
    strip.putdata([
        tuple(round(channel * 255) for channel in values[start:start + 3]) + (255,)
        for values, start in colors
    ])
    mapped = recolor(strip, colorway(key)).load()
    for index, (values, start) in enumerate(colors):
        values[start:start + 3] = [round(channel / 255, 4) for channel in mapped[index, 0][:3]]
    return json.dumps(animation, separators=(",", ":"))


def remove_retired_assets() -> None:
    for key, _, _ in ALL_VARIANTS:
        if key in SHORTLIST_KEYS:
            continue
        (COMPOSE_DRAWABLE / f"app_icon_{key}.png").unlink(missing_ok=True)
        (COMPOSE_DRAWABLE / f"app_logo_wordmark_{key}.png").unlink(missing_ok=True)
        SPLASH_ANIMATION.with_name(f"splash_{key}.json").unlink(missing_ok=True)


def generate_preview_board(icons: list[tuple[str, Image.Image]]) -> None:
    columns = 6
    tile_width = 220
    tile_height = 244
    margin = 32
    header_height = 104
    rows = (len(icons) + columns - 1) // columns
    board = Image.new(
        "RGB",
        (margin * 2 + columns * tile_width, header_height + margin + rows * tile_height),
        (8, 8, 10),
    )
    draw = ImageDraw.Draw(board)
    title_font = ImageFont.truetype(FONT_REGULAR, 34)
    label_font = ImageFont.truetype(FONT_REGULAR, 18)
    draw.text((margin, 28), "NUVIO / APP ICON CATALOGUE", fill=(245, 245, 247), font=title_font)
    draw.text((margin, 70), f"{len(icons)} shortlisted colorways · pure black field", fill=(150, 150, 158), font=label_font)

    for index, (label, icon) in enumerate(icons):
        row = index // columns
        column = index % columns
        x = margin + column * tile_width
        y = header_height + row * tile_height
        draw.rounded_rectangle(
            (x + 6, y + 6, x + tile_width - 6, y + tile_height - 8),
            radius=24,
            fill=(17, 17, 20),
            outline=(42, 42, 47),
            width=1,
        )
        preview = resized(icon, 168)
        board.paste(preview, (x + 26, y + 22))
        text_bounds = draw.textbbox((0, 0), label, font=label_font)
        text_width = text_bounds[2] - text_bounds[0]
        draw.text(
            (x + (tile_width - text_width) / 2, y + 204),
            label,
            fill=(232, 232, 237),
            font=label_font,
        )

    PREVIEW_BOARD.parent.mkdir(parents=True, exist_ok=True)
    board.save(PREVIEW_BOARD, "PNG", optimize=True)


def generate() -> None:
    COMPOSE_DRAWABLE.mkdir(parents=True, exist_ok=True)
    remove_retired_assets()
    previews = []

    for key, filename, label in VARIANTS:
        transparent = Image.open(COLORWAYS / "transparent" / filename).convert("RGBA")
        expanded = expanded_logo(transparent, max_width_ratio=0.70, max_height_ratio=0.74)
        black = on_black(expanded)
        previews.append((label, black))

        if key != "original":
            SPLASH_ANIMATION.with_name(f"splash_{key}.json").write_text(
                launch_animation(key),
                encoding="utf-8",
            )

        resized(black, 256).save(
            COMPOSE_DRAWABLE / f"app_icon_{key}.png",
            "PNG",
            optimize=True,
        )
        wordmark_for(transparent).save(
            COMPOSE_DRAWABLE / f"app_logo_wordmark_{key}.png",
            "PNG",
            optimize=True,
        )

    generate_preview_board(previews)


if __name__ == "__main__":
    generate()
