package app.pocketcode.kshim.swing.text.html;

import app.pocketcode.kshim.swing.text.MutableAttributeSet;

public class HTMLEditorKit {
    public static class ParserCallback {
        public ParserCallback() {}
        public void handleText(char[] data, int pos) {}
        public void handleStartTag(HTML.Tag t, MutableAttributeSet a, int pos) {}
        public void handleEndTag(HTML.Tag t, int pos) {}
        public void handleSimpleTag(HTML.Tag t, MutableAttributeSet a, int pos) {}
    }
}
