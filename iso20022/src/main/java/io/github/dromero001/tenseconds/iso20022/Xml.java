package io.github.dromero001.tenseconds.iso20022;

import java.util.ArrayDeque;
import java.util.Deque;

/** Writes elements one after another. The schema checks the result, so this only has to escape and close. */
final class Xml {

    private final StringBuilder out = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
    private final Deque<String> open = new ArrayDeque<>();

    Xml(Schema schema) {
        out.append("<Document xmlns=\"").append(schema.namespace).append("\">");
        open.push("Document");
    }

    Xml in(String... names) {
        for (String name : names) {
            out.append('<').append(name).append('>');
            open.push(name);
        }
        return this;
    }

    Xml out(int levels) {
        for (int i = 0; i < levels; i++) {
            out.append("</").append(open.pop()).append('>');
        }
        return this;
    }

    Xml put(String name, String value) {
        return in(name).text(value).out(1);
    }

    /** An element inside others that contain nothing else. */
    Xml put(String[] path, String value) {
        return in(path).text(value).out(path.length);
    }

    Xml euros(String name, String amount) {
        out.append('<').append(name).append(" Ccy=\"EUR\">").append(amount).append("</").append(name).append('>');
        return this;
    }

    private Xml text(String value) {
        value.codePoints().forEach(c -> {
            switch (c) {
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '&' -> out.append("&amp;");
                default -> out.appendCodePoint(c);
            }
        });
        return this;
    }

    String finish() {
        return out(open.size()).out.toString();
    }
}
