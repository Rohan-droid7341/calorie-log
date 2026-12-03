package local.calorielog;

enum Palette {
    SAND("Sand", 0xFF27271E, 0xFF554B3C, 0xFFF2EADF, 0xFFDFD2BC, 0xFF43542B, 0xFFFFFDF7,
            R.drawable.widget_sand_surface, R.drawable.widget_sand_button, R.drawable.widget_sand_accent, R.drawable.widget_sand_header),
    OLIVE("Olive", 0xFFF3F2E7, 0xFFDCE5AE, 0xFF293823, 0xFF405036, 0xFFDCE5AE, 0xFF243220,
            R.drawable.widget_olive_surface, R.drawable.widget_olive_button, R.drawable.widget_olive_accent, R.drawable.widget_olive_header),
    STONE("Stone", 0xFFFFF6E9, 0xFFE5D1B4, 0xFF292A29, 0xFF434541, 0xFFE5D1B4, 0xFF292A29,
            R.drawable.widget_stone_surface, R.drawable.widget_stone_button, R.drawable.widget_stone_accent, R.drawable.widget_stone_header);

    final String title;
    final int ink, muted, surfaceColor, buttonColor, accentColor, onAccent;
    static final int HEADER_INK = 0xFFFFF8EA;
    final int surface, button, accent, header;

    Palette(String title, int ink, int muted, int surfaceColor, int buttonColor, int accentColor,
            int onAccent, int surface, int button, int accent, int header) {
        this.title = title;
        this.ink = ink;
        this.muted = muted;
        this.surfaceColor = surfaceColor;
        this.buttonColor = buttonColor;
        this.accentColor = accentColor;
        this.onAccent = onAccent;
        this.surface = surface;
        this.button = button;
        this.accent = accent;
        this.header = header;
    }

    static Palette get(int index) {
        Palette[] values = values();
        return index >= 0 && index < values.length ? values[index] : SAND;
    }
}
