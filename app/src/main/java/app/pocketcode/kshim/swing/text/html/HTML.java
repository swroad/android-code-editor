package app.pocketcode.kshim.swing.text.html;

public class HTML {
    public static class Tag {
        private final String name;
        private final boolean breaks;
        public Tag(String name, boolean breaks) { this.name = name; this.breaks = breaks; }
        public boolean breaksFlow() { return breaks; }
        @Override public String toString() { return name; }
    }
}
