package com.analysis.analyzer;

import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.ThisExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

public class SpringDependencyAnalyzer {

    private static final Set<String> CONTROLLER_ANNOTATIONS = new HashSet<String>(Arrays.asList("RestController", "Controller"));
    private static final Set<String> MAPPING_ANNOTATIONS = new HashSet<String>(Arrays.asList(
            "RequestMapping", "GetMapping", "PostMapping", "PutMapping", "DeleteMapping", "PatchMapping"));
    private static final Set<String> THRIFT_ENDPOINT_ANNOTATIONS = new HashSet<String>(Arrays.asList(
            "ThriftService", "ThriftController"));

    public AnalysisResult analyze(Path sourceRoot) throws IOException {
        List<Path> javaFiles = new ArrayList<Path>();
        List<Path> xmlFiles = new ArrayList<Path>();
        try (Stream<Path> stream = Files.walk(sourceRoot)) {
            stream.forEach(path -> {
                String pathStr = path.toString();
                if (pathStr.endsWith(".java")) {
                    javaFiles.add(path);
                } else if (pathStr.endsWith(".xml")) {
                    xmlFiles.add(path);
                }
            });
        }

        List<CompilationUnit> units = new ArrayList<CompilationUnit>();
        for (Path javaFile : javaFiles) {
            units.add(StaticJavaParser.parse(javaFile));
        }

        Map<String, ClassInfo> classes = buildClassInfo(units);
        Set<String> internalClassNames = classes.keySet();

        XmlWiringInfo xmlWiringInfo = parseXmlWiring(xmlFiles, internalClassNames);

        Map<String, Map<String, String>> externalBeanFields = new HashMap<String, Map<String, String>>();
        Set<String> externalBeans = new HashSet<String>();
        for (ClassInfo classInfo : classes.values()) {
            Map<String, String> fieldMap = new HashMap<String, String>();
            for (FieldInfo field : classInfo.getFields()) {
                String resolvedInternalType = xmlWiringInfo.getResolvedInternalType(classInfo.getClassName(), field.getName());
                if (resolvedInternalType != null) {
                    continue;
                }
                if (!internalClassNames.contains(field.getTypeName())) {
                    fieldMap.put(field.getName(), field.getTypeName());
                    externalBeans.add(field.getTypeName());
                }
            }
            externalBeanFields.put(classInfo.getClassName(), fieldMap);
        }

        externalBeans.addAll(xmlWiringInfo.getExternalBeanTypes());

        Map<MethodId, Set<String>> methodStrongDeps = new HashMap<MethodId, Set<String>>();
        Map<MethodId, Set<MethodId>> reverseCalls = new HashMap<MethodId, Set<MethodId>>();
        Set<MethodId> endpoints = new HashSet<MethodId>();

        for (CompilationUnit unit : units) {
            for (ClassOrInterfaceDeclaration cls : unit.findAll(ClassOrInterfaceDeclaration.class)) {
                String className = cls.getNameAsString();
                Map<String, String> classFields = allFields(cls);
                Map<String, String> externalFields = externalBeanFields.containsKey(className)
                        ? externalBeanFields.get(className) : Collections.<String, String>emptyMap();
                Map<String, String> internalBeanFields = classFields.entrySet().stream()
                        .filter(e -> internalClassNames.contains(e.getValue()))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

                Map<String, String> xmlInternalMappings = xmlWiringInfo.getInternalFieldMappings(className);
                internalBeanFields.putAll(xmlInternalMappings);

                boolean restController = hasAnyAnnotation(cls.getAnnotations(), CONTROLLER_ANNOTATIONS);
                boolean thriftEndpoint = isThriftEndpointClass(cls);

                for (MethodDeclaration method : cls.getMethods()) {
                    MethodId methodId = new MethodId(className, method.getNameAsString(), method.getParameters().size());
                    if (!methodStrongDeps.containsKey(methodId)) {
                        methodStrongDeps.put(methodId, new HashSet<String>());
                    }

                    if (restController && hasAnyAnnotation(method.getAnnotations(), MAPPING_ANNOTATIONS)) {
                        endpoints.add(methodId);
                    }
                    if (thriftEndpoint && method.isPublic()) {
                        endpoints.add(methodId);
                    }

                    for (MethodCallExpr call : method.findAll(MethodCallExpr.class)) {
                        int arity = call.getArguments().size();
                        Optional<Expression> scope = call.getScope();

                        if (scope.isPresent() && scope.get().isNameExpr()) {
                            String scopeName = scope.get().asNameExpr().getNameAsString();
                            if (externalFields.containsKey(scopeName)) {
                                methodStrongDeps.get(methodId).add(externalFields.get(scopeName));
                                continue;
                            }
                            if (internalBeanFields.containsKey(scopeName)) {
                                MethodId callee = new MethodId(internalBeanFields.get(scopeName), call.getNameAsString(), arity);
                                addReverseCall(reverseCalls, callee, methodId);
                                continue;
                            }
                        }

                        if (!scope.isPresent() || scope.get() instanceof ThisExpr) {
                            MethodId callee = new MethodId(className, call.getNameAsString(), arity);
                            addReverseCall(reverseCalls, callee, methodId);
                        }
                    }
                }
            }
        }

        propagateStrongDependencies(methodStrongDeps, reverseCalls);

        Map<MethodId, Set<String>> endpointStrongDependencies = new HashMap<MethodId, Set<String>>();
        for (MethodId endpoint : endpoints) {
            Set<String> deps = methodStrongDeps.containsKey(endpoint)
                    ? methodStrongDeps.get(endpoint) : Collections.<String>emptySet();
            endpointStrongDependencies.put(endpoint, new HashSet<String>(deps));
        }

        return new AnalysisResult(new HashSet<String>(externalBeans), immutableCopy(methodStrongDeps), endpointStrongDependencies);
    }

    private XmlWiringInfo parseXmlWiring(List<Path> xmlFiles, Set<String> internalClassNames) {
        XmlWiringInfo info = new XmlWiringInfo();
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);

        for (Path xmlFile : xmlFiles) {
            try {
                DocumentBuilder builder = factory.newDocumentBuilder();
                Document document = builder.parse(xmlFile.toFile());
                Element root = document.getDocumentElement();
                if (root == null) {
                    continue;
                }

                Map<String, String> beanIdToClassSimpleName = new HashMap<String, String>();
                org.w3c.dom.NodeList beanNodes = root.getElementsByTagName("bean");
                for (int i = 0; i < beanNodes.getLength(); i++) {
                    Node node = beanNodes.item(i);
                    if (!(node instanceof Element)) {
                        continue;
                    }
                    Element bean = (Element) node;
                    String beanId = firstNonBlank(bean.getAttribute("id"), bean.getAttribute("name"));
                    String className = bean.getAttribute("class");
                    if (isBlank(beanId) || isBlank(className)) {
                        continue;
                    }
                    beanIdToClassSimpleName.put(beanId, simpleName(className));
                }

                for (int i = 0; i < beanNodes.getLength(); i++) {
                    Node node = beanNodes.item(i);
                    if (!(node instanceof Element)) {
                        continue;
                    }
                    Element bean = (Element) node;
                    String beanClass = simpleName(bean.getAttribute("class"));
                    if (isBlank(beanClass)) {
                        continue;
                    }

                    org.w3c.dom.NodeList propertyNodes = bean.getElementsByTagName("property");
                    for (int j = 0; j < propertyNodes.getLength(); j++) {
                        Node propertyNode = propertyNodes.item(j);
                        if (!(propertyNode instanceof Element)) {
                            continue;
                        }
                        Element property = (Element) propertyNode;
                        String fieldName = property.getAttribute("name");
                        String ref = property.getAttribute("ref");
                        if (isBlank(fieldName) || isBlank(ref)) {
                            continue;
                        }
                        String targetClass = beanIdToClassSimpleName.get(ref);
                        if (targetClass == null) {
                            continue;
                        }
                        if (internalClassNames.contains(targetClass)) {
                            info.addInternalFieldMapping(beanClass, fieldName, targetClass);
                        } else {
                            info.addExternalBeanType(targetClass);
                        }
                    }
                }
            } catch (Exception ignore) {
                // 忽略无法解析的 XML，保证分析主流程继续。
            }
        }
        return info;
    }

    private static boolean isThriftEndpointClass(ClassOrInterfaceDeclaration cls) {
        if (hasAnyAnnotation(cls.getAnnotations(), THRIFT_ENDPOINT_ANNOTATIONS)) {
            return true;
        }
        NodeList<ClassOrInterfaceType> implementedTypes = cls.getImplementedTypes();
        for (ClassOrInterfaceType type : implementedTypes) {
            String name = type.getNameAsString();
            if (name.endsWith("Iface") || name.endsWith("$Iface")) {
                return true;
            }
        }
        return false;
    }

    private static String simpleName(String fullTypeName) {
        if (isBlank(fullTypeName)) {
            return "";
        }
        int idx = fullTypeName.lastIndexOf('.');
        if (idx < 0) {
            return fullTypeName;
        }
        return fullTypeName.substring(idx + 1);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String firstNonBlank(String first, String second) {
        if (!isBlank(first)) {
            return first;
        }
        if (!isBlank(second)) {
            return second;
        }
        return "";
    }

    private static void addReverseCall(Map<MethodId, Set<MethodId>> reverseCalls, MethodId callee, MethodId caller) {
        Set<MethodId> callers = reverseCalls.get(callee);
        if (callers == null) {
            callers = new HashSet<MethodId>();
            reverseCalls.put(callee, callers);
        }
        callers.add(caller);
    }

    private static void propagateStrongDependencies(Map<MethodId, Set<String>> methodStrongDeps,
                                                    Map<MethodId, Set<MethodId>> reverseCalls) {
        Deque<MethodId> queue = new ArrayDeque<MethodId>(methodStrongDeps.keySet());
        Set<MethodId> enqueued = new HashSet<MethodId>(queue);

        while (!queue.isEmpty()) {
            MethodId callee = queue.poll();
            enqueued.remove(callee);
            Set<String> calleeDeps = methodStrongDeps.containsKey(callee)
                    ? methodStrongDeps.get(callee) : Collections.<String>emptySet();
            Set<MethodId> callers = reverseCalls.containsKey(callee)
                    ? reverseCalls.get(callee) : Collections.<MethodId>emptySet();
            for (MethodId caller : callers) {
                Set<String> callerDeps = methodStrongDeps.get(caller);
                if (callerDeps == null) {
                    callerDeps = new HashSet<String>();
                    methodStrongDeps.put(caller, callerDeps);
                }
                int before = callerDeps.size();
                callerDeps.addAll(calleeDeps);
                if (callerDeps.size() > before && !enqueued.contains(caller)) {
                    queue.offer(caller);
                    enqueued.add(caller);
                }
            }
        }
    }

    private Map<String, ClassInfo> buildClassInfo(List<CompilationUnit> units) {
        Map<String, ClassInfo> result = new HashMap<String, ClassInfo>();
        for (CompilationUnit unit : units) {
            String packageName = unit.getPackageDeclaration().isPresent()
                    ? unit.getPackageDeclaration().get().getNameAsString() : "";
            for (ClassOrInterfaceDeclaration cls : unit.findAll(ClassOrInterfaceDeclaration.class)) {
                List<FieldInfo> fields = new ArrayList<FieldInfo>();
                for (FieldDeclaration fd : cls.getFields()) {
                    for (VariableDeclarator variable : fd.getVariables()) {
                        fields.add(new FieldInfo(variable.getNameAsString(), variable.getType().asString()));
                    }
                }

                List<MethodId> methods = new ArrayList<MethodId>();
                for (MethodDeclaration m : cls.getMethods()) {
                    methods.add(new MethodId(cls.getNameAsString(), m.getNameAsString(), m.getParameters().size()));
                }

                Set<String> annotations = cls.getAnnotations().stream()
                        .map(a -> a.getName().getIdentifier())
                        .collect(Collectors.toSet());

                result.put(cls.getNameAsString(), new ClassInfo(cls.getNameAsString(), packageName, annotations, fields, methods));
            }
        }
        return result;
    }

    private static Map<MethodId, Set<String>> immutableCopy(Map<MethodId, Set<String>> input) {
        Map<MethodId, Set<String>> copy = new HashMap<MethodId, Set<String>>();
        for (Map.Entry<MethodId, Set<String>> entry : input.entrySet()) {
            copy.put(entry.getKey(), new HashSet<String>(entry.getValue()));
        }
        return copy;
    }

    private static boolean hasAnyAnnotation(NodeList<AnnotationExpr> annotations, Set<String> names) {
        return annotations.stream().map(a -> a.getName().getIdentifier()).anyMatch(names::contains);
    }

    private static Map<String, String> allFields(ClassOrInterfaceDeclaration cls) {
        Map<String, String> fields = new HashMap<String, String>();
        for (FieldDeclaration fd : cls.getFields()) {
            for (VariableDeclarator variable : fd.getVariables()) {
                fields.put(variable.getNameAsString(), variable.getType().asString());
            }
        }
        return fields;
    }

    private static class XmlWiringInfo {
        private final Map<String, Map<String, String>> internalFieldMappings = new HashMap<String, Map<String, String>>();
        private final Set<String> externalBeanTypes = new HashSet<String>();

        void addInternalFieldMapping(String className, String fieldName, String targetClassName) {
            Map<String, String> byField = internalFieldMappings.get(className);
            if (byField == null) {
                byField = new HashMap<String, String>();
                internalFieldMappings.put(className, byField);
            }
            byField.put(fieldName, targetClassName);
        }

        void addExternalBeanType(String typeName) {
            externalBeanTypes.add(typeName);
        }

        Map<String, String> getInternalFieldMappings(String className) {
            Map<String, String> map = internalFieldMappings.get(className);
            return map == null ? Collections.<String, String>emptyMap() : map;
        }

        String getResolvedInternalType(String className, String fieldName) {
            Map<String, String> byField = internalFieldMappings.get(className);
            if (byField == null) {
                return null;
            }
            return byField.get(fieldName);
        }

        Set<String> getExternalBeanTypes() {
            return externalBeanTypes;
        }
    }
}
