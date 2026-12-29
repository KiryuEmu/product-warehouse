package com.productwarehouse.product.model;

import java.util.List;

/**
 * 某一网店平台下的商品规格维度，例如「颜色分类：黑色 / 灰色」「尺码：L / XL」。
 * 同一商品可以针对抖音、微信、快手分别配置不同的规格维度与取值。
 */
public record PlatformSpecGroup(String name, List<String> values) {
}
