package com.productwarehouse.platform.spi;

import com.productwarehouse.common.model.PlatformType;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class PlatformRegistry {

    private final Map<PlatformType, PlatformProductAdapter> adapters;

    public PlatformRegistry(List<PlatformProductAdapter> adapterList) {
        EnumMap<PlatformType, PlatformProductAdapter> map = new EnumMap<>(PlatformType.class);
        for (PlatformProductAdapter adapter : adapterList) {
            PlatformProductAdapter previous = map.put(adapter.platform(), adapter);
            if (previous != null) {
                throw new IllegalStateException("存在重复的平台适配器: " + adapter.platform());
            }
        }
        this.adapters = Map.copyOf(map);
    }

    public PlatformProductAdapter get(PlatformType platform) {
        PlatformProductAdapter adapter = adapters.get(platform);
        if (adapter == null) {
            throw new PlatformApiException("未找到平台适配器: " + platform);
        }
        return adapter;
    }
}
