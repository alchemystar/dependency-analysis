package com.analysis.analyzer;

public class FieldInfo {
    private final String name;
    private final String typeName;

    public FieldInfo(String name, String typeName) {
        this.name = name;
        this.typeName = typeName;
    }

    public String getName() {
        return name;
    }

    public String getTypeName() {
        return typeName;
    }
}
