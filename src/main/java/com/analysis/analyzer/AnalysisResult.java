package com.analysis.analyzer;

import java.util.Map;
import java.util.Set;

public class AnalysisResult {
    private final Set<String> externalBeans;
    private final Map<MethodId, Set<String>> methodStrongDependencies;
    private final Map<MethodId, Set<String>> endpointStrongDependencies;

    public AnalysisResult(Set<String> externalBeans,
                          Map<MethodId, Set<String>> methodStrongDependencies,
                          Map<MethodId, Set<String>> endpointStrongDependencies) {
        this.externalBeans = externalBeans;
        this.methodStrongDependencies = methodStrongDependencies;
        this.endpointStrongDependencies = endpointStrongDependencies;
    }

    public Set<String> getExternalBeans() {
        return externalBeans;
    }

    public Map<MethodId, Set<String>> getMethodStrongDependencies() {
        return methodStrongDependencies;
    }

    public Map<MethodId, Set<String>> getEndpointStrongDependencies() {
        return endpointStrongDependencies;
    }
}
