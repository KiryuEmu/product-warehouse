package com.productwarehouse.publish.entity;

public enum TaskType {
    PUBLISH("发布"),
    DELIST("下架");

    private final String label;

    TaskType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
