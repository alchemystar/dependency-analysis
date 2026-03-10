package com.analysis.analyzer;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Set;

public class AnalyzerApplication {

    public static void main(String[] args) throws Exception {
        Path srcPath = args.length > 0 ? Paths.get(args[0]) : Paths.get("src/main/java");

        SpringDependencyAnalyzer analyzer = new SpringDependencyAnalyzer();
        AnalysisResult result = analyzer.analyze(srcPath);

        System.out.println("=== External Bean Candidates ===");
        result.getExternalBeans().stream().sorted().forEach(bean -> System.out.println("- " + bean));

        System.out.println("\n=== Endpoint Strong Dependencies ===");
        for (Map.Entry<MethodId, Set<String>> entry : result.getEndpointStrongDependencies().entrySet()) {
            System.out.println(entry.getKey() + " => " + entry.getValue());
        }
    }
}
