package com.productwarehouse.platform.adapter;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.platform.spi.DelistCommand;
import com.productwarehouse.platform.spi.FetchCommand;
import com.productwarehouse.platform.spi.PlatformApiException;
import com.productwarehouse.platform.spi.PlatformProductAdapter;
import com.productwarehouse.platform.spi.PlatformProductSnapshot;
import com.productwarehouse.platform.spi.PlatformPublishResult;
import com.productwarehouse.platform.spi.PublishCommand;
import com.productwarehouse.platform.spi.SkuSnapshot;
import com.productwarehouse.product.model.PlatformSpecGroup;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Template adapter. It only simulates success when {@code app.platform.mock-enabled=true}.
 * Replace / extend it with the official SDK implementation for each platform.
 */
public abstract class AbstractMockPlatformAdapter implements PlatformProductAdapter {

    protected final AppProperties appProperties;

    protected AbstractMockPlatformAdapter(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    /** Guard so mock mode can never silently pretend to be a real platform integration. */
    protected void ensureMockEnabled() {
        if (!appProperties.getPlatform().isMockEnabled()) {
            throw new PlatformApiException(platform().getLabel()
                    + " 开放平台 API 尚未接入（当前为模板，仅支持 mock 模式）");
        }
    }

    @Override
    public PlatformPublishResult publish(PublishCommand command) {
        ensureMockEnabled();
        String id = "MOCK-" + platform().name() + "-" + command.shop().shopId() + "-" + command.product().productNo();
        Map<String, List<PlatformSpecGroup>> specsByPlatform = command.product().platformSpecs();
        List<PlatformSpecGroup> specs = specsByPlatform == null ? null : specsByPlatform.get(platform().name());
        String message = "模拟发布成功";
        if (specs != null && !specs.isEmpty()) {
            String names = specs.stream().map(PlatformSpecGroup::name).reduce((a, b) -> a + "、" + b).orElse("");
            message += "（已应用" + platform().getLabel() + "规格：" + names + "）";
        }
        return new PlatformPublishResult(id, message);
    }

    @Override
    public PlatformPublishResult delist(DelistCommand command) {
        ensureMockEnabled();
        if (command.platformProductId() == null || command.platformProductId().isBlank()) {
            throw new PlatformApiException("缺少平台商品 ID，无法下架");
        }
        return new PlatformPublishResult(command.platformProductId(), "模拟下架成功");
    }

    @Override
    public PlatformProductSnapshot fetch(FetchCommand command) {
        ensureMockEnabled();
        PlatformType type = platform();
        String platformProductId = command.platformProductId() == null || command.platformProductId().isBlank()
                ? "MOCK-FETCH-" + type.name() : command.platformProductId();
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("mock", true);
        attributes.put("platform", type.name());
        List<SkuSnapshot> skus = List.of(new SkuSnapshot(
                "MOCK-SKU-" + type.name(), "模拟默认规格", new BigDecimal("99.00"), 100, Map.of()));
        return new PlatformProductSnapshot(platformProductId,
                type.getLabel() + " 模拟采集商品（占位数据）",
                "此数据由模拟适配器生成，仅用于联调采集到商品仓库的标准数据结构。",
                null, List.of(), attributes, skus);
    }
}
