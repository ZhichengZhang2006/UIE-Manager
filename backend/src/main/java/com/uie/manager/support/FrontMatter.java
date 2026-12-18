package com.uie.manager.support;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 极简 front matter 解析器。
 *
 * <p>原 Node 版用 YAML-lite 子集；这里保持同样的语义：只认顶层 key/value、
 * 行内数组 [a, b]、布尔与数字，块数组 - item 也支持。嵌套对象按缩进处理。</p>
 */
public final class FrontMatter {

    private static final Pattern KEY = Pattern.compile(
            "^(?:\"([^\"]*)\"|'([^']*)'|([A-Za-z0-9_.\\-\\u4e00-\\u9fa5]+))\\s*:\\s*(.*)$");

    private FrontMatter() {}

    public record Parsed(Map<String, Object> meta, String body, boolean hasFront) {}

    public static Parsed parse(String text) {
        String src = text == null ? "" : text;
        if (src.startsWith("\uFEFF")) src = src.substring(1);
        src = src.replace("\r\n", "\n");

        if (!src.startsWith("---\n")) {
            return new Parsed(Map.of(), src, false);
        }
        int end = src.indexOf("\n---", 4);
        if (end < 0) return new Parsed(Map.of(), src, false);

        String fm = src.substring(4, end);
        String body = src.substring(end + 4);
        if (body.startsWith("\n")) body = body.substring(1);

        List<Line> lines = new ArrayList<>();
        for (String raw : fm.split("\n", -1)) {
            String t = raw.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            int indent = raw.length() - raw.stripLeading().length();
            lines.add(new Line(indent, t));
        }
        Map<String, Object> meta;
        try {
            meta = parseBlock(lines);
        } catch (RuntimeException e) {
            meta = new LinkedHashMap<>();
        }
        return new Parsed(meta, body, true);
    }

    private record Line(int indent, String text) {}

    private static Map<String, Object> parseBlock(List<Line> lines) {
        Map<String, Object> out = new LinkedHashMap<>();
        int i = 0;
        while (i < lines.size()) {
            Line ln = lines.get(i);
            Matcher m = KEY.matcher(ln.text());
            if (!m.matches()) { i++; continue; }

            String key = m.group(1) != null ? m.group(1)
                    : m.group(2) != null ? m.group(2)
                    : m.group(3);
            String rest = m.group(4) == null ? "" : m.group(4);

            if (rest.isEmpty()) {
                int j = i + 1;
                List<Line> sub = new ArrayList<>();
                while (j < lines.size() && lines.get(j).indent() > ln.indent()) {
                    sub.add(lines.get(j));
                    j++;
                }
                if (!sub.isEmpty() && sub.get(0).text().startsWith("- ")) {
                    List<Object> arr = new ArrayList<>();
                    for (Line s : sub) {
                        String t = s.text();
                        if (t.startsWith("- ")) arr.add(scalar(t.substring(2).trim()));
                    }
                    out.put(key, arr);
                } else if (!sub.isEmpty()) {
                    out.put(key, parseBlock(sub));
                } else {
                    out.put(key, "");
                }
                i = j;
            } else {
                out.put(key, scalar(rest));
                i++;
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public static Object scalar(String v) {
        if (v == null) return "";
        v = v.trim();
        if (v.isEmpty()) return "";
        if (v.startsWith("[") && v.endsWith("]")) {
            String inner = v.substring(1, v.length() - 1).trim();
            if (inner.isEmpty()) return new ArrayList<>();
            List<Object> arr = new ArrayList<>();
            for (String part : inner.split(",")) {
                Object s = scalar(part);
                if (!"".equals(s)) arr.add(s);
            }
            return arr;
        }
        if (v.length() >= 2
                && ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'")))) {
            return v.substring(1, v.length() - 1);
        }
        if (v.equalsIgnoreCase("true") || v.equalsIgnoreCase("yes")) return Boolean.TRUE;
        if (v.equalsIgnoreCase("false") || v.equalsIgnoreCase("no")) return Boolean.FALSE;
        if (v.equals("null") || v.equals("~")) return null;
        if (v.matches("-?\\d+")) {
            try { return Long.parseLong(v); } catch (NumberFormatException ignored) { /* fallthrough */ }
        }
        if (v.matches("-?\\d+\\.\\d+")) {
            try { return Double.parseDouble(v); } catch (NumberFormatException ignored) { /* fallthrough */ }
        }
        return v;
    }

    /* ---------------- 取值辅助 ---------------- */

    public static String str(Map<String, Object> m, String key, String def) {
        Object v = m.get(key);
        if (v == null) return def;
        String s = String.valueOf(v);
        return s.isEmpty() ? def : s;
    }

    public static int intVal(Map<String, Object> m, String key, int def) {
        Object v = m.get(key);
        if (v == null) return def;
        try { return (int) Double.parseDouble(String.valueOf(v)); }
        catch (NumberFormatException e) { return def; }
    }

    @SuppressWarnings("unchecked")
    public static List<String> list(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v == null) return List.of();
        if (v instanceof List<?> l) {
            List<String> out = new ArrayList<>();
            for (Object o : l) {
                if (o != null && !String.valueOf(o).isEmpty()) out.add(String.valueOf(o));
            }
            return out;
        }
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? List.of() : List.of(s);
    }

    /** 只修改 front matter 中某个顶层字段，保留正文和其余字段；无 front matter 时原样返回。 */
    public static String setTopLevel(String content, String key, String value) {
        if (content == null || content.isEmpty()) return content == null ? "" : content;
        boolean bom = content.startsWith("\uFEFF");
        String src = bom ? content.substring(1) : content;
        String nl = src.contains("\r\n") ? "\r\n" : "\n";
        String norm = src.replace("\r\n", "\n");
        if (!norm.startsWith("---\n")) return content;
        int end = norm.indexOf("\n---", 4);
        if (end < 0) return content;
        String head = norm.substring(4, end);
        String safe = value == null ? "" : value.replace("\n", " ").replace("\r", " ").trim();
        String[] lines = head.split("\n", -1);
        java.util.regex.Pattern keyPattern = java.util.regex.Pattern.compile("^" + java.util.regex.Pattern.quote(key) + "\\s*:.*$");
        boolean replaced = false;
        for (int i = 0; i < lines.length; i++) {
            if (keyPattern.matcher(lines[i]).matches()) {
                lines[i] = key + ": " + safe;
                replaced = true;
                break;
            }
        }
        String newHead = String.join("\n", lines);
        if (!replaced) newHead = newHead.isEmpty() ? key + ": " + safe : newHead + "\n" + key + ": " + safe;
        String out = "---\n" + newHead + norm.substring(end);
        if ("\r\n".equals(nl)) out = out.replace("\n", "\r\n");
        if (bom) out = "\uFEFF" + out;
        return out;
    }

    /** 组装成 front matter 文本块（不含首尾 ---） */
    public static String render(Map<String, Object> meta) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> e : meta.entrySet()) {
            Object v = e.getValue();
            if (v == null) continue;
            if (v instanceof List<?> l) {
                if (l.isEmpty()) continue;
                List<String> parts = new ArrayList<>();
                for (Object o : l) parts.add(String.valueOf(o));
                sb.append(e.getKey()).append(": [").append(String.join(", ", parts)).append("]\n");
            } else if (v instanceof Map<?, ?> mm) {
                if (mm.isEmpty()) continue;
                sb.append(e.getKey()).append(":\n");
                for (Map.Entry<?, ?> me : mm.entrySet()) {
                    sb.append("  ").append(me.getKey()).append(": ").append(me.getValue()).append('\n');
                }
            } else {
                String s = String.valueOf(v);
                if (s.isEmpty()) continue;
                sb.append(e.getKey()).append(": ").append(s).append('\n');
            }
        }
        return sb.toString();
    }
}
