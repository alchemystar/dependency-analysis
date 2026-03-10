package com.analysis.analyzer;

import java.util.Objects;

public final class MethodId {
    private final String className;
    private final String methodName;
    private final int arity;

    public MethodId(String className, String methodName, int arity) {
        this.className = className;
        this.methodName = methodName;
        this.arity = arity;
    }

    public String getClassName() {
        return className;
    }

    public String getMethodName() {
        return methodName;
    }

    public int getArity() {
        return arity;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        MethodId methodId = (MethodId) o;
        return arity == methodId.arity
                && Objects.equals(className, methodId.className)
                && Objects.equals(methodName, methodId.methodName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(className, methodName, arity);
    }

    @Override
    public String toString() {
        return className + "#" + methodName + "(" + arity + ")";
    }
}
