package com.productwarehouse.media.service;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 模板内置的演示素材生成器：根据主题确定性地绘制 SVG 商品海报。
 * 仅用于演示热门采集、图片预览等流程，不代表真实平台商品图或真实 AI 生成结果。
 */
@Service
public class DemoMediaService {

    private static final String[][] PALETTES = {
            {"#312e81", "#6d28d9", "#c4b5fd", "#f0abfc"},
            {"#0c4a6e", "#0284c7", "#67e8f9", "#a7f3d0"},
            {"#7c2d12", "#ea580c", "#fcd34d", "#fee2e2"},
            {"#064e3b", "#059669", "#6ee7b7", "#fde68a"},
            {"#1e293b", "#475569", "#93c5fd", "#fbcfe8"},
            {"#831843", "#db2777", "#fda4af", "#fef3c7"}
    };

    public String demoUrl(String theme, String variant) {
        return "/api/media/demo/" + theme + "/" + variant;
    }

    public byte[] renderSvg(String theme, String variant) {
        String safeTheme = theme == null ? "" : theme.toLowerCase(Locale.ROOT);
        String safeVariant = variant == null ? "main" : variant;
        int seed = Math.abs((safeTheme + "-" + safeVariant + "-" + safeTheme.hashCode()).hashCode());
        String[] palette = PALETTES[Math.abs(safeTheme.hashCode()) % PALETTES.length];
        String label = labelFor(safeTheme);
        String subLabel = variantLabel(safeVariant);
        int circleX = 180 + seed % 760;
        int circleY = 160 + (seed / 7) % 500;
        int circleR = 260 + seed % 170;
        int accentX = 760 - seed % 520;
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1200\" height=\"1200\" viewBox=\"0 0 1200 1200\">"
                + "<defs>"
                + "<linearGradient id=\"bg\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\">"
                + "<stop offset=\"0%\" stop-color=\"" + palette[0] + "\"/>"
                + "<stop offset=\"55%\" stop-color=\"" + palette[1] + "\"/>"
                + "<stop offset=\"100%\" stop-color=\"" + palette[2] + "\"/>"
                + "</linearGradient>"
                + "<radialGradient id=\"glow\" cx=\"30%\" cy=\"25%\" r=\"80%\">"
                + "<stop offset=\"0%\" stop-color=\"" + palette[3] + "\" stop-opacity=\"0.65\"/>"
                + "<stop offset=\"100%\" stop-color=\"" + palette[3] + "\" stop-opacity=\"0\"/>"
                + "</radialGradient>"
                + "</defs>"
                + "<rect width=\"1200\" height=\"1200\" fill=\"url(#bg)\"/>"
                + "<rect width=\"1200\" height=\"1200\" fill=\"url(#glow)\"/>"
                + "<circle cx=\"" + circleX + "\" cy=\"" + circleY + "\" r=\"" + circleR + "\" fill=\"" + palette[3] + "\" fill-opacity=\"0.14\"/>"
                + "<circle cx=\"" + circleX + "\" cy=\"" + circleY + "\" r=\"" + (circleR + 70) + "\" fill=\"none\" stroke=\"#ffffff\" stroke-opacity=\"0.14\" stroke-width=\"2\"/>"
                + "<circle cx=\"" + accentX + "\" cy=\"930\" r=\"330\" fill=\"#ffffff\" fill-opacity=\"0.07\"/>"
                + "<rect x=\"150\" y=\"250\" width=\"900\" height=\"700\" rx=\"64\" fill=\"#ffffff\" fill-opacity=\"0.13\" stroke=\"#ffffff\" stroke-opacity=\"0.28\" stroke-width=\"2\"/>"
                + "<rect x=\"205\" y=\"300\" width=\"10\" height=\"104\" rx=\"5\" fill=\"" + palette[3] + "\"/>"
                + "<text x=\"240\" y=\"352\" font-family=\"'Microsoft YaHei','PingFang SC','Noto Sans SC',Arial,sans-serif\" font-size=\"34\" font-weight=\"600\" letter-spacing=\"9\" fill=\"#ffffff\" fill-opacity=\"0.92\">PRODUCT WAREHOUSE</text>"
                + "<text x=\"240\" y=\"396\" font-family=\"'Microsoft YaHei','PingFang SC','Noto Sans SC',Arial,sans-serif\" font-size=\"24\" letter-spacing=\"4\" fill=\"#ffffff\" fill-opacity=\"0.6\">PRODUCT VISUAL · DEMO</text>"
                + "<text x=\"600\" y=\"655\" text-anchor=\"middle\" font-family=\"'Microsoft YaHei','PingFang SC','Noto Sans SC',sans-serif\" font-size=\"190\" font-weight=\"700\" fill=\"#ffffff\">" + xml(label) + "</text>"
                + "<line x1=\"430\" y1=\"728\" x2=\"770\" y2=\"728\" stroke=\"#ffffff\" stroke-opacity=\"0.35\" stroke-width=\"2\"/>"
                + "<text x=\"600\" y=\"800\" text-anchor=\"middle\" font-family=\"'Microsoft YaHei','PingFang SC','Noto Sans SC',sans-serif\" font-size=\"38\" letter-spacing=\"5\" fill=\"#ffffff\" fill-opacity=\"0.88\">" + xml(subLabel) + "</text>"
                + "<text x=\"150\" y=\"1068\" font-family=\"'Microsoft YaHei','PingFang SC','Noto Sans SC',sans-serif\" font-size=\"26\" letter-spacing=\"3\" fill=\"#ffffff\" fill-opacity=\"0.72\">模板内置演示图 · 不代表真实平台商品图片</text>"
                + "<text x=\"1050\" y=\"1068\" text-anchor=\"end\" font-family=\"Arial,sans-serif\" font-size=\"26\" letter-spacing=\"3\" fill=\"#ffffff\" fill-opacity=\"0.55\">DEMO / " + ((seed % 90) + 10) + "</text>"
                + "</svg>";
        return svg.getBytes(StandardCharsets.UTF_8);
    }

    private String labelFor(String theme) {
        if (theme.startsWith("hot-douyin")) {
            return "抖音热销";
        }
        if (theme.startsWith("hot-wechat")) {
            return "微信好物";
        }
        if (theme.startsWith("hot-kuaishou")) {
            return "快手爆款";
        }
        return switch (theme) {
            case "hoodie" -> "加绒卫衣";
            case "cup" -> "保温杯";
            case "warmer" -> "暖手宝";
            default -> "精选好物";
        };
    }

    private String variantLabel(String variant) {
        if ("main".equals(variant)) {
            return "主图 · 精选好物";
        }
        if ("1".equals(variant)) {
            return "详情图 · 材质与工艺";
        }
        if ("2".equals(variant)) {
            return "详情图 · 场景与搭配";
        }
        return "细节展示";
    }

    private static String xml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
