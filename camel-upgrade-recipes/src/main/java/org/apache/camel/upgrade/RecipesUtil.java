/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.camel.upgrade;

import org.jspecify.annotations.Nullable;
import org.openrewrite.*;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.*;
import org.openrewrite.marker.Markers;
import org.openrewrite.marker.SearchResult;
import org.openrewrite.xml.XmlIsoVisitor;
import org.openrewrite.xml.tree.Xml;
import org.openrewrite.yaml.YamlIsoVisitor;
import org.openrewrite.yaml.tree.Yaml;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.openrewrite.Tree.randomId;

public class RecipesUtil {

    private static Pattern kebabCasePattern =  Pattern.compile("-(.)");

    // ---------------- visitors
    public static TreeVisitor<?, ExecutionContext> newVisitor(AbstractCamelJavaVisitor visitor) {
        return Preconditions.check(new UsesType<>("org.apache.camel..*", false), visitor);
    }

    public static TreeVisitor<?, ExecutionContext> newVisitor(String requiredImport, AbstractCamelJavaVisitor visitor) {
        return Preconditions.check(new UsesType<>(requiredImport, false), visitor);
    }

    // ---------------- Camel YAML DSL precondition
    private static final Set<String> CAMEL_DSL_ROOT_KEYS = Set.of(
            "route", "routes", "from", "rest", "beans",
            "route-configuration", "routeConfiguration",
            "route-template", "routeTemplate",
            "templated-route", "templatedRoute",
            "rest-configuration", "restConfiguration",
            "error-handler", "errorHandler",
            "on-exception", "onException",
            "intercept", "intercept-from", "interceptFrom",
            "intercept-send-to-endpoint", "interceptSendToEndpoint",
            "dataFormats", "data-formats");

    public static TreeVisitor<?, ExecutionContext> camelYamlDslPrecondition() {
        return new YamlIsoVisitor<ExecutionContext>() {
            @Override
            public Yaml.Document visitDocument(Yaml.Document document, ExecutionContext ctx) {
                if (hasCamelRootKey(document.getBlock())) {
                    return SearchResult.found(document);
                }
                return document;
            }
        };
    }

    public static boolean hasCamelRootKey(Yaml.Block block) {
        if (block instanceof Yaml.Mapping) {
            return ((Yaml.Mapping) block).getEntries().stream()
                    .anyMatch(entry -> CAMEL_DSL_ROOT_KEYS.contains(entry.getKey().getValue()));
        }
        if (block instanceof Yaml.Sequence) {
            return ((Yaml.Sequence) block).getEntries().stream()
                    .map(Yaml.Sequence.Entry::getBlock)
                    .anyMatch(RecipesUtil::hasCamelRootKey);
        }
        return false;
    }

    // ---------------- Camel XML DSL precondition
    private static final Set<String> CAMEL_XML_DSL_ROOT_TAGS = Set.of(
            "camel", "routes", "route",
            "routeConfigurations", "routeConfiguration",
            "routeTemplates", "routeTemplate",
            "templatedRoutes", "templatedRoute",
            "rests", "rest", "restConfiguration",
            "camelContext", "routeContext", "bean", "beans");

    // Elements that only ever appear in a Camel document, wherever they happen to be nested
    private static final Set<String> CAMEL_CONTEXT_TAGS = Set.of("camelContext", "routeContext");

    private static final String CAMEL_NAMESPACE = "camel.apache.org";

    private static final String SPRING_BEANS_NAMESPACE = "springframework.org/schema/beans";

    /**
     * Matches documents whose root element belongs to the Camel XML DSL, so that Simple expressions are
     * not rewritten in unrelated XML such as Spring bean definitions, where ${...} is a property placeholder.
     */
    public static TreeVisitor<?, ExecutionContext> camelXmlDslPrecondition() {
        return new XmlIsoVisitor<ExecutionContext>() {
            @Override
            public Xml.Document visitDocument(Xml.Document document, ExecutionContext ctx) {
                if (isCamelXmlDsl(document.getRoot())) {
                    return SearchResult.found(document);
                }
                return document;
            }
        };
    }

    public static boolean isCamelXmlDsl(Xml.@Nullable Tag root) {
        if (root == null) {
            return false;
        }

        // A Camel namespace or a Camel context element is conclusive wherever it sits in the document.
        // This is what makes the classic Spring and Blueprint layouts work, where a <camelContext> is
        // nested in a <beans> or <blueprint> root that carries a foreign namespace.
        if (hasCamelMarker(root)) {
            return true;
        }

        // Otherwise fall back on the root element. Camel XML is frequently written without any
        // namespace, but <bean> and <beans> are shared with Spring, whose namespace rules them out.
        return !declaresNamespace(root, SPRING_BEANS_NAMESPACE) && CAMEL_XML_DSL_ROOT_TAGS.contains(root.getName());
    }

    private static boolean hasCamelMarker(Xml.Tag tag) {
        if (declaresNamespace(tag, CAMEL_NAMESPACE) || CAMEL_CONTEXT_TAGS.contains(tag.getName())) {
            return true;
        }
        return tag.getChildren().stream().anyMatch(RecipesUtil::hasCamelMarker);
    }

    private static boolean declaresNamespace(Xml.Tag root, String namespaceFragment) {
        return root.getAttributes().stream()
                .anyMatch(a -> a.getKeyAsString().startsWith("xmlns")
                               && a.getValueAsString().contains(namespaceFragment));
    }

    //---------------- annotations helpers

    public static J.@Nullable Assignment findAnnotationArgument(J.Annotation annotation, String name) {
        if (annotation.getArguments() == null) {
            return null;
        }
        for (Expression argument : annotation.getArguments()) {
            if (isAnnotationArgument(argument, name)) {
                return (J.Assignment) argument;
            }
        }
        return null;
    }

    public static boolean isAnnotationArgument(Expression argument, String name) {
        return argument instanceof J.Assignment &&
               ((J.Assignment) argument).getVariable() instanceof J.Identifier &&
               name.equals(((J.Identifier) ((J.Assignment) argument).getVariable()).getSimpleName());
    }

    public static J.Assignment createAnnotationArgument(Space prefix, String name, Expression value) {
        return new J.Assignment(randomId(), prefix, Markers.EMPTY,
                new J.Identifier(randomId(), Space.EMPTY, Markers.EMPTY, Collections.emptyList(), name, null, null),
                new JLeftPadded<>(Space.SINGLE_SPACE, value.withPrefix(Space.SINGLE_SPACE), Markers.EMPTY),
                null);
    }

    public static J.NewArray createArrayInitializer(Expression element, Space afterElement) {
        return new J.NewArray(randomId(), Space.EMPTY, Markers.EMPTY, null, Collections.emptyList(),
                JContainer.build(Space.EMPTY,
                        Collections.singletonList(new JRightPadded<>(element, afterElement, Markers.EMPTY)),
                        Markers.EMPTY),
                null);
    }

    public static J.FieldAccess createConstantReference(String type, String constant) {
        JavaType.ShallowClass owner = JavaType.ShallowClass.build(type);
        // without a field type, the name reads as a fully qualified reference to the type, which AddImport shortens
        JavaType.Variable field = new JavaType.Variable(null,
                Flag.Public.getBitMask() | Flag.Static.getBitMask() | Flag.Final.getBitMask(),
                constant, owner, owner, Collections.emptyList());
        return new J.FieldAccess(randomId(), Space.EMPTY, Markers.EMPTY,
                new J.Identifier(randomId(), Space.EMPTY, Markers.EMPTY, Collections.emptyList(),
                        owner.getClassName(), owner, null),
                new JLeftPadded<>(Space.EMPTY,
                        new J.Identifier(randomId(), Space.EMPTY, Markers.EMPTY, Collections.emptyList(), constant,
                                owner, field),
                        Markers.EMPTY),
                owner);
    }

    public static J.Literal createBooleanLiteral(boolean value) {
        return new J.Literal(randomId(), Space.EMPTY, Markers.EMPTY, value, String.valueOf(value), null,
                JavaType.Primitive.Boolean);
    }

    public static boolean methodInvocationAreArgumentEmpty(J.MethodInvocation mi) {
        return mi.getArguments().stream().filter(e -> !(e instanceof J.Empty)).findAny().isEmpty();
    }

    //-------------- methods helping with comments ----

    public static Comment createMultinlineComment(String text) {
        return new TextComment(true, text, null, Markers.EMPTY);
    }

    /// Puts a multiline comment in front of the element, unless one with the same text is already there, so that
    /// a recipe running again returns the element unchanged.
    public static <T extends J> T withMultilineComment(T element, String text) {
        if (isCommentBeforeElement(element, text)) {
            return element;
        }
        return element.withComments(Collections.singletonList(createMultinlineComment(text)));
    }

    public static Comment createComment(String text) {
        return new TextComment(false, text, null, Markers.EMPTY);
    }

    public static Xml.Comment createXmlComment(String text) {
        return new Xml.Comment(UUID.randomUUID(), null, Markers.EMPTY, text);
    }

    public static boolean isCommentBeforeElement(J element, String comment) {
        return element != null &&
                element.getPrefix() != null &&
                element.getPrefix().getComments() != null &&
                !element.getPrefix().getComments().isEmpty() &&
                element.getPrefix().getComments().stream()
                        .filter(c -> (c instanceof TextComment && comment.equals(((TextComment) c).getText())))
                        .findAny().isPresent();
    }

    //--------------- typeCast helper --------------------------------

    public static J createTypeCast(Object type, Expression arg) {
        return new J.TypeCast(
                Tree.randomId(),
                Space.EMPTY,
                Markers.EMPTY,
                RecipesUtil.createParentheses(type),
                arg);
    }

    public static J.Parentheses<Expression> createParenthesizedExpression(Expression expression) {
        return new J.Parentheses<>(Tree.randomId(), Space.EMPTY, Markers.EMPTY, padRight(expression));
    }

    //--------------- method invocation helpers --------------------------------

    /// Turns `select.method(..)` into `select.call().method(..)`.
    public static J.MethodInvocation insertCallBefore(J.MethodInvocation mi, String call) {
        return insertCallBefore(mi, call, Collections.emptyList());
    }

    /// Turns `select.method(..)` into `select.call(arguments).method(..)`.
    public static J.MethodInvocation insertCallBefore(J.MethodInvocation mi, String call, List<Expression> arguments) {
        List<JRightPadded<Expression>> paddedArguments = new ArrayList<>(arguments.size());
        for (Expression argument : arguments) {
            paddedArguments.add(padRight(argument));
        }
        J.MethodInvocation inserted = new J.MethodInvocation(randomId(), Space.EMPTY, Markers.EMPTY,
                mi.getPadding().getSelect(), null,
                new J.Identifier(randomId(), Space.EMPTY, Markers.EMPTY, Collections.emptyList(), call, null, null),
                JContainer.build(Space.EMPTY, paddedArguments, Markers.EMPTY), null);
        return mi.getPadding().withSelect(padRight(inserted));
    }

    /// Turns `select.method(..)` into `select.call().newName(arguments)`.
    public static J.MethodInvocation replaceWithCallChain(
            J.MethodInvocation mi, String call, String newName, List<Expression> arguments) {
        return insertCallBefore(mi, call)
                .withName(mi.getName().withSimpleName(newName))
                .withArguments(arguments);
    }

    /// Gives the invocation the type of the same method declared by `declaringType`, so that a matcher of the
    /// method it replaced doesn't match it again.
    public static J.MethodInvocation withDeclaringType(J.MethodInvocation mi, String declaringType) {
        JavaType.Method type = mi.getMethodType();
        if (type == null) {
            return mi;
        }
        return mi.withName(mi.getName().withType(type.withDeclaringType(JavaType.ShallowClass.build(declaringType))));
    }

    // -------------------- other helper methods

    public static <T> J.ControlParentheses createParentheses(T t) {
        return new J.ControlParentheses(
                Tree.randomId(),
                Space.EMPTY,
                Markers.EMPTY,
                padRight(t));
    }

    public static J.Identifier createIdentifier(Space prefix, String name, String type) {
        return new J.Identifier(
                randomId(), prefix, Markers.EMPTY, Collections.emptyList(), name,
                JavaType.ShallowClass.build(type), null);
    }

    public static Expression createNullExpression() {
        return new J.Literal(UUID.randomUUID(), Space.SINGLE_SPACE, Markers.EMPTY, null, "null", null, JavaType.Primitive.Null);
    }

    public static J.Literal createStringLiteral(String value) {
        return new J.Literal(
                UUID.randomUUID(), Space.EMPTY, Markers.EMPTY, value, "\"" + value + "\"", null, JavaType.Primitive.String);
    }

    private static <T> JRightPadded<T> padRight(T tree) {
        return new JRightPadded<>(tree, Space.EMPTY, Markers.EMPTY);
    }

    public static String getProperty(Cursor cursor) {
        StringBuilder asProperty = new StringBuilder();
        Iterator<Object> path = cursor.getPath();
        int i = 0;
        while (path.hasNext()) {
            Object next = path.next();
            if (next instanceof Yaml.Mapping.Entry) {
                Yaml.Mapping.Entry entry = (Yaml.Mapping.Entry) next;
                if (i++ > 0) {
                    asProperty.insert(0, '.');
                }
                asProperty.insert(0, entry.getKey().getValue());
            }
            if (next instanceof Xml.Tag) {
                Xml.Tag t = (Xml.Tag) next;
                if (i++ > 0) {
                    asProperty.insert(0, '/');
                }
                asProperty.insert(0, t.getName());
            }
        }
        return asProperty.toString();
    }

    public enum Category {
        DATAMINING("datamining"),
        AI("ai"),
        API("api"),
        AZURE("azure"),
        BATCH("batch"),
        BIGDATA("bigdata"),
        BITCOIN("bitcoin"),
        BLOCKCHAIN("blockchain"),
        CACHE("cache"),
        CHAT("chat"),
        CLOUD("cloud"),
        CLUSTERING("clustering"),
        CMS("cms"),
        COMPUTE("compute"),
        COMPUTING("computing"),
        CONTAINER("container"),
        CORE("core"),
        CRM("crm"),
        DATA("data"),
        DATABASE("database"),
        DATAGRID("datagrid"),
        DEEPLEARNING("deeplearning"),
        DEPLOYMENT("deployment"),
        DOCUMENT("document"),
        ENDPOINT("endpoint"),
        ENGINE("engine"),
        EVENTBUS("eventbus"),
        FILE("file"),
        HADOOP("hadoop"),
        HCM("hcm"),
        HL7("hl7"),
        HTTP("http"),
        IOT("iot"),
        IPFS("ipfs"),
        JAVA("java"),
        LDAP("ldap"),
        LEDGER("ledger"),
        LOCATION("location"),
        LOG("log"),
        MAIL("mail"),
        MANAGEMENT("management"),
        MESSAGING("messaging"),
        MLLP("mllp"),
        MOBILE("mobile"),
        MONITORING("monitoring"),
        NETWORKING("networking"),
        NOSQL("nosql"),
        OPENAPI("openapi"),
        PAAS("paas"),
        PAYMENT("payment"),
        PLANNING("planning"),
        PRINTING("printing"),
        PROCESS("process"),
        QUEUE("queue"),
        REACTIVE("reactive"),
        REPORTING("reporting"),
        REST("rest"),
        RPC("rpc"),
        RSS("rss"),
        SAP("sap"),
        SCHEDULING("scheduling"),
        SCRIPT("script"),
        SEARCH("search"),
        SECURITY("security"),
        SERVERLESS("serverless"),
        SHEETS("sheets"),
        SOAP("soap"),
        SOCIAL("social"),
        SPRING("spring"),
        SQL("sql"),
        STREAMS("streams"),
        SUPPORT("support"),
        SWAGGER("swagger"),
        SYSTEM("system"),
        TCP("tcp"),
        TESTING("testing"),
        TRANSFORMATION("transformation"),
        UDP("udp"),
        VALIDATION("validation"),
        VOIP("voip"),
        WEBSERVICE("webservice"),
        WEBSOCKET("websocket"),
        WORKFLOW("workflow");

        private final String value;

        Category(final String value) {
            this.value = value;
        }

        /**
         * Returns the string representation of this value
         *
         * @return Returns the string representation of this value
         */
        public String getValue() {
            return this.value;
        }
    }

    public static String kebabCaseToCamelCase(String kebabCase) {
        return kebabCasePattern
                .matcher(kebabCase)
                .replaceAll(mr -> mr.group(1).toUpperCase());
    }

    public static @Nullable String getValueFromScalar(Yaml y) {
        if(y instanceof Yaml.Scalar) {
            return ((Yaml.Scalar) y).getValue();
        }
        return null;
    }

    public static @Nullable String replacePropertyInUrl(String uri, String component, String oldProperty, String newProperty, String optionalValuePrefix) {
        if(uri.startsWith(component) && uri.contains(oldProperty)) {

            if(optionalValuePrefix != null) {
                Matcher m = Pattern.compile(String.format("(^%s[:?].*)%s=(['\"]?.+$)", component, oldProperty)).matcher(uri);
                if (m.find()) {
                    return m.group(1) + newProperty + "=" + optionalValuePrefix + m.group(2);
                }
            } else {
                throw new IllegalArgumentException("Replace without prefix is not implemented yet!");
            }
        }
        return null;
    }

    /**
     * Transform a string using the provided pattern and replacement.
     *
     * @param value The original string
     * @param pattern The compiled regex pattern to match
     * @param replacement The replacement string using ${1}, ${2}, etc. for capturing groups
     * @return Optional containing the transformed string, or empty if the pattern doesn't match
     */
    public static Optional<String> transform(String value, Pattern pattern, String replacement) {
        Matcher matcher = pattern.matcher(value);
        if (!matcher.matches()) {
            return Optional.empty();
        }

        String result = replacement;

        // Replace all ${n} placeholders with corresponding capturing groups
        for (int i = 1; i <= matcher.groupCount(); i++) {
            String groupValue = matcher.group(i);
            // Replace with group value, or empty string if group is null
            result = result.replace("${" + i + "}", groupValue != null ? groupValue : "");
        }

        return Optional.of(result);
    }
}
