package com.productwarehouse.publish.entity;

public enum ListingStatus {
    ON_SALE("已上架"),
    OFF_SALE("已下架");

    private final String label;

    ListingStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
