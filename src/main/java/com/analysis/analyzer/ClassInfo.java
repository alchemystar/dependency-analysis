package com.analysis.analyzer;

import java.util.List;
import java.util.Set;

public class ClassInfo {
    private final String className;
    private final String packageName;
    private final Set<String> annotations;
    private final List<FieldInfo> fields;
    private final List<MethodId> methods;

    public ClassInfo(String className, String packageName, Set<String> annotations, List<FieldInfo> fields, List<MethodId> methods) {
        this.className = className;
        this.packageName = packageName;
        this.annotations = annotations;
        this.fields = fields;
        this.methods = methods;
    }

    public String getClassName() {
        return className;
    }

    public String getPackageName() {
        return packageName;
    }

    public Set<String> getAnnotations() {
        return annotations;
    }

    public List<FieldInfo> getFields() {
        return fields;
    }

    public List<MethodId> getMethods() {
        return methods;
    }

    public boolean hasAnnotation(String annotation) {
        return annotations.contains(annotation);
    }

    public String fullName() {
        if (packageName == null || packageName.isEmpty()) {
            return className;
        }
        return packageName + "." + className;
    }
}
