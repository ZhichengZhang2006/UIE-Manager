package com.uie.manager.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** front matter 解析的行为测试。 */
class FrontMatterTest {

    @Test
    @DisplayName("解析基本标量与正文")
    void parseBasic() {
        String src = """
                ---
                title: 测试标题
                order: 3
                status: done
                ---

                # 正文
                内容
                """;
        FrontMatter.Parsed p = FrontMatter.parse(src);
        assertTrue(p.hasFront());
        assertEquals("测试标题", p.meta().get("title"));
        assertEquals(3L, p.meta().get("order"));
        assertEquals("done", p.meta().get("status"));
        assertTrue(p.body().contains("# 正文"));
        assertFalse(p.body().startsWith("---"));
    }

    @Test
    @DisplayName("行内数组与带引号的值")
    void parseInlineArray() {
        String src = """
                ---
                title: "带 空格 的标题"
                tags: [核心机制, ASPR, 散射]
                ---
                body
                """;
        FrontMatter.Parsed p = FrontMatter.parse(src);
        assertEquals("带 空格 的标题", p.meta().get("title"));
        assertEquals(List.of("核心机制", "ASPR", "散射"), FrontMatter.list(p.meta(), "tags"));
    }

    @Test
    @DisplayName("嵌套 metrics 对象")
    void parseNested() {
        String src = """
                ---
                title: x
                metrics:
                  PSNR: 30.0237
                  SSIM: 0.93646
                ---
                body
                """;
        FrontMatter.Parsed p = FrontMatter.parse(src);
        assertTrue(p.meta().get("metrics") instanceof Map);
        Map<?, ?> m = (Map<?, ?>) p.meta().get("metrics");
        assertEquals(30.0237, ((Number) m.get("PSNR")).doubleValue(), 1e-9);
        assertEquals(0.93646, ((Number) m.get("SSIM")).doubleValue(), 1e-9);
    }

    @Test
    @DisplayName("块数组")
    void parseBlockArray() {
        String src = """
                ---
                title: x
                tags:
                  - a
                  - b
                ---
                body
                """;
        FrontMatter.Parsed p = FrontMatter.parse(src);
        assertEquals(List.of("a", "b"), FrontMatter.list(p.meta(), "tags"));
    }

    @Test
    @DisplayName("没有 front matter 时正文原样返回")
    void noFrontMatter() {
        String src = "# 只有正文\n没有元信息";
        FrontMatter.Parsed p = FrontMatter.parse(src);
        assertFalse(p.hasFront());
        assertTrue(p.meta().isEmpty());
        assertEquals(src, p.body());
    }

    @Test
    @DisplayName("未闭合的 front matter 不吞掉正文")
    void unclosed() {
        String src = "---\ntitle: x\n\n没有结束标记";
        FrontMatter.Parsed p = FrontMatter.parse(src);
        assertFalse(p.hasFront());
        assertTrue(p.body().contains("没有结束标记"));
    }

    @Test
    @DisplayName("布尔与空值")
    void parseScalars() {
        String src = """
                ---
                a: true
                b: no
                c: null
                d: 12.5
                ---
                """;
        Map<String, Object> m = FrontMatter.parse(src).meta();
        assertEquals(Boolean.TRUE, m.get("a"));
        assertEquals(Boolean.FALSE, m.get("b"));
        assertNull(m.get("c"));
        assertEquals(12.5, ((Number) m.get("d")).doubleValue(), 1e-9);
    }

    @Test
    @DisplayName("取值辅助带默认值")
    void helpers() {
        Map<String, Object> m = FrontMatter.parse("---\ntitle: t\n---\n").meta();
        assertEquals("t", FrontMatter.str(m, "title", "x"));
        assertEquals("fallback", FrontMatter.str(m, "missing", "fallback"));
        assertEquals(999, FrontMatter.intVal(m, "missing", 999));
        assertEquals(List.of(), FrontMatter.list(m, "missing"));
    }
}
