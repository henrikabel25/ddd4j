package com.ddd4j.spikes.columnscope;

import java.util.List;

public final class ColumnScopeSpikeFixtures {

    private ColumnScopeSpikeFixtures() {
    }

    public record SpikeAddress(String city, String secretNote) {
    }

    public record SpikeOrderItem(String skuCode, String skuSecret) {
    }

    public record SpikeCustomer(String customerName, String customerPhone, SpikeAddress address,
            List<SpikeOrderItem> items) {
    }

    public static SpikeCustomer customer() {
        return new SpikeCustomer("张三", "13800000000",
                new SpikeAddress("杭州", "地址备注"),
                List.of(new SpikeOrderItem("SKU-1", "成本价-9.9"), new SpikeOrderItem("SKU-2", "成本价-19.9")));
    }
}
