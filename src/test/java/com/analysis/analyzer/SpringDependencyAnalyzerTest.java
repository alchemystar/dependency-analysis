package com.analysis.analyzer;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpringDependencyAnalyzerTest {

    @Test
    void shouldPropagateStrongDependencyToHttpEndpoint() throws Exception {
        SpringDependencyAnalyzer analyzer = new SpringDependencyAnalyzer();
        Path samplePath = Paths.get("src/test/resources/sample");

        AnalysisResult result = analyzer.analyze(samplePath);

        assertTrue(result.getExternalBeans().contains("PaymentClient"));

        MethodId strongEndpoint = new MethodId("OrderController", "place", 1);
        MethodId weakEndpoint = new MethodId("OrderController", "local", 1);

        assertEquals(Collections.singleton("PaymentClient"), result.getEndpointStrongDependencies().get(strongEndpoint));
        assertEquals(Collections.emptySet(), result.getEndpointStrongDependencies().get(weakEndpoint));
    }

    @Test
    void shouldSupportThriftEndpointAndXmlWiring() throws Exception {
        SpringDependencyAnalyzer analyzer = new SpringDependencyAnalyzer();
        Path samplePath = Paths.get("src/test/resources/sample");

        AnalysisResult result = analyzer.analyze(samplePath);

        assertTrue(result.getExternalBeans().contains("PaymentThriftClient"));

        MethodId thriftEndpoint = new MethodId("ThriftOrderEndpoint", "placeOrder", 1);
        Set<String> deps = result.getEndpointStrongDependencies().get(thriftEndpoint);

        assertEquals(Collections.singleton("PaymentClient"), deps);
    }
}
