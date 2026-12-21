package app.pocketcode.kshim.swing.text.html.parser;

import app.pocketcode.kshim.swing.text.html.HTML;
import app.pocketcode.kshim.swing.text.html.HTMLEditorKit;
import java.io.IOException;
import java.io.Reader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A tiny HTML tokenizer: enough to turn compiler messages with tags into plain text. */
public class ParserDelegator {
    private static final Pattern TAG = Pattern.compile("<(/?)([a-zA-Z0-9]+)[^>]*?(/?)>");

    public ParserDelegator() {}

    public void parse(Reader reader, HTMLEditorKit.ParserCallback cb, boolean ignoreCharSet) throws IOException {
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[4096];
        int n;
        while ((n = reader.read(buf)) > 0) sb.append(buf, 0, n);
        String html = sb.toString();
        Matcher m = TAG.matcher(html);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) {
                String text = html.substring(last, m.start()).replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&nbsp;", " ");
                cb.handleText(text.toCharArray(), last);
            }
            String name = m.group(2).toLowerCase();
            boolean breaks = name.equals("br") || name.equals("p") || name.equals("div") || name.equals("li") || name.equals("tr");
            HTML.Tag tag = new HTML.Tag(name, breaks);
            if (!m.group(1).isEmpty()) cb.handleEndTag(tag, m.start());
            else if (!m.group(3).isEmpty() || name.equals("br")) cb.handleSimpleTag(tag, null, m.start());
            else cb.handleStartTag(tag, null, m.start());
            last = m.end();
        }
        if (last < html.length()) cb.handleText(html.substring(last).toCharArray(), last);
    }
}
