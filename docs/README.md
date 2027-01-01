# Documentation

![Radiante: a lush cave open to the sunrise](images/scenes/hero.webp)

The player documentation is written here once, in English ([docs/en](en/README.md)) and Spanish
([docs/es](es/README.md)), and [g2806.net](https://g2806.net) shows it from the default branch. [docs/dev](dev/README.md) is
for working on Radiante, in English only.

What the website relies on, checked by `python dev/docs.py --check`:

- **`nav.json`** has the groups, the order and each page in both languages. A page's `id` is its address on the website:
  never change one that is out. A new page goes there, in both languages, and in the two `README.md`.
- One H1 a page, which is its title. No HTML.
- Links between pages and pictures are relative; pictures are in `images/` and have alt text.
- Notes are `> [!NOTE]`, `> [!TIP]` and `> [!WARNING]`.
- A table of settings has the columns `Control | Range / Values | Default | What it does` (`Control | Rango / Valores | Por
  defecto | Qué hace`), in that order.
- `<!-- compare -->` on the line before a table of pictures to compare, one a column.
- The advanced settings reference is written by `python dev/docs.py` from the mod's own texts and defaults: run it after
  changing one.
