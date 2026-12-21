package app.pocketcode.kshim.awt;

public class Color {
    private final int rgb;
    public Color(int rgb) { this.rgb = rgb; }
    @Override public int hashCode() { return rgb; }
    @Override public boolean equals(Object o) { return o instanceof Color && ((Color) o).rgb == rgb; }
}
