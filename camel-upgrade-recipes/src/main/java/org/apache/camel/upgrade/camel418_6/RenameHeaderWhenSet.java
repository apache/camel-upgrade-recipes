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
package org.apache.camel.upgrade.camel418_6;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import org.apache.camel.upgrade.AbstractCamelJavaVisitor;
import org.apache.camel.upgrade.AbstractCamelXmlVisitor;
import org.apache.camel.upgrade.RecipesUtil;
import org.openrewrite.Cursor;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.Validated;
import org.openrewrite.internal.ListUtils;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.marker.Markers;
import org.openrewrite.xml.tree.Xml;
import org.openrewrite.yaml.YamlIsoVisitor;
import org.openrewrite.yaml.tree.Yaml;

/**
 * Renames a header only where a route sets it: {@code setHeader} in the Java DSL and on a {@code Message},
 * {@code <setHeader name="...">} in the XML DSL and {@code setHeader: name:} in the YAML DSL. Reads of the header
 * ({@code getHeader}, {@code ${header.x}}, {@code header("x")}) are left alone.
 * <p>
 * For a header that a consumer still sets under the old name, while a producer now reads a new one (for example
 * {@code CamelPubNubChannel} and {@code CamelPubNubOverrideChannel}). In the Java DSL the first argument of
 * {@code setHeader} may be the string literal, the qualified constant ({@code constantClass} with {@code oldConstantName})
 * or the Endpoint DSL header name builder method ({@code oldHeaderNameBuilderMethod}).
 * <p>
 * In a file that sets the old header, {@code removeHeader} of it, and {@code removeHeaders} with exactly its name as
 * pattern or exclude pattern, gets the {@code removeHeaderComment} review comment: it may remove (or keep) what the
 * route set, the override now, or the header the consumer set. Renaming it would be wrong in the second case, leaving
 * it alone in the first. Elsewhere it acts on the header the consumer set and is left alone. As the headers of a
 * message, names are matched without regard to case. A YAML document with a removal the comment cannot be put in
 * front of (in a flow sequence of steps, or a step parsed as one scalar) gets the comment at its top.
 * <p>
 * Not covered, and left to a review: a header set with {@code setHeaders}, a statically imported constant, the compact
 * YAML form {@code setHeader: {name: ..., ...}}, a ProducerTemplate ({@code sendBodyAndHeader}, ...),
 * {@code FluentProducerTemplate.withHeader} or a map of headers.
 */
public class RenameHeaderWhenSet extends Recipe {

    @Option(displayName = "Old header name", description = "The header name a route sets today.",
            example = "CamelPubNubChannel")
    String oldHeaderName;

    @Option(displayName = "New header name", description = "The header name to set instead.",
            example = "CamelPubNubOverrideChannel")
    String newHeaderName;

    @Option(displayName = "Constant class", description = "Fully qualified class of the header constants.",
            example = "org.apache.camel.component.pubnub.PubNubConstants", required = false)
    String constantClass;

    @Option(displayName = "Old constant name", description = "The constant holding the old header name.",
            example = "CHANNEL", required = false)
    String oldConstantName;

    @Option(displayName = "New constant name", description = "The constant holding the new header name.",
            example = "OVERRIDE_CHANNEL", required = false)
    String newConstantName;

    @Option(displayName = "Old header name builder method",
            description = "Method pattern of the Endpoint DSL header name builder method of the old header.",
            example = "org.apache.camel.builder.endpoint.dsl.PubNubEndpointBuilderFactory.PubNubHeaderNameBuilder pubNubChannel()",
            required = false)
    String oldHeaderNameBuilderMethod;

    @Option(displayName = "New header name builder method name",
            description = "Name of the Endpoint DSL header name builder method of the new header.",
            example = "pubNubOverrideChannel", required = false)
    String newHeaderNameBuilderMethod;

    @Option(displayName = "Remove header comment",
            description = "The review comment for removeHeader of the old header in a file that sets it. It starts with "
                          + "the JIRA key, which identifies a comment already added.",
            example = " CAMEL-25888: review this removeHeader.", required = false)
    String removeHeaderComment;

    public RenameHeaderWhenSet() {
    }

    public void setOldHeaderName(String oldHeaderName) {
        this.oldHeaderName = oldHeaderName;
    }

    public void setNewHeaderName(String newHeaderName) {
        this.newHeaderName = newHeaderName;
    }

    public void setConstantClass(String constantClass) {
        this.constantClass = constantClass;
    }

    public void setOldConstantName(String oldConstantName) {
        this.oldConstantName = oldConstantName;
    }

    public void setNewConstantName(String newConstantName) {
        this.newConstantName = newConstantName;
    }

    public void setOldHeaderNameBuilderMethod(String oldHeaderNameBuilderMethod) {
        this.oldHeaderNameBuilderMethod = oldHeaderNameBuilderMethod;
    }

    public void setNewHeaderNameBuilderMethod(String newHeaderNameBuilderMethod) {
        this.newHeaderNameBuilderMethod = newHeaderNameBuilderMethod;
    }

    public void setRemoveHeaderComment(String removeHeaderComment) {
        this.removeHeaderComment = removeHeaderComment;
    }

    @Override
    public Validated<Object> validate() {
        return super.validate().and(ReviewComment.validateComment(removeHeaderComment));
    }

    /** Whether {@code key} names the header in a removeHeader ({@code name}) or removeHeaders step (the patterns). */
    static boolean isNameKey(String step, String key) {
        return "removeHeader".equals(step) ? "name".equals(key) : "pattern".equals(key) || "excludePattern".equals(key);
    }

    @Override
    public String getDisplayName() {
        return "Rename a Camel header where it is set";
    }

    @Override
    public String getDescription() {
        return "Renames a header in setHeader of the Java, XML and YAML DSLs and in Message.setHeader, but not where "
               + "the header is read, and adds a review comment to removeHeader of it in a file that sets it.";
    }

    @Override
    public List<Recipe> getRecipeList() {
        return Arrays.asList(new JavaRecipe(this), new XmlRecipe(this), new YamlRecipe(this));
    }

    private abstract static class Part extends Recipe {
        final RenameHeaderWhenSet options;

        Part(RenameHeaderWhenSet options) {
            this.options = options;
        }

        @Override
        public String getDescription() {
            return options.getDescription();
        }
    }

    private static final class JavaRecipe extends Part {
        JavaRecipe(RenameHeaderWhenSet options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Rename a header where it is set in Java";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return RecipesUtil.newVisitor(new AbstractCamelJavaVisitor() {
                // matchOverrides=true: the methods are invoked on subtypes (DefaultMessage, RouteDefinition, ...)
                private final MethodMatcher messageSetHeader
                        = new MethodMatcher("org.apache.camel.Message setHeader(String, Object)", true);
                private final MethodMatcher dslSetHeader
                        = new MethodMatcher("org.apache.camel.model.ProcessorDefinition setHeader(String, ..)", true);
                private final MethodMatcher messageRemoveHeader
                        = new MethodMatcher("org.apache.camel.Message removeHeader(String)", true);
                private final MethodMatcher dslRemoveHeader
                        = new MethodMatcher("org.apache.camel.model.ProcessorDefinition removeHeader(String)", true);
                private final MethodMatcher messageRemoveHeaders
                        = new MethodMatcher("org.apache.camel.Message removeHeaders(String, ..)", true);
                private final MethodMatcher dslRemoveHeaders
                        = new MethodMatcher("org.apache.camel.model.ProcessorDefinition removeHeaders(String, ..)", true);
                private final MethodMatcher builderMethod = options.oldHeaderNameBuilderMethod == null
                        ? null : new MethodMatcher(options.oldHeaderNameBuilderMethod);

                @Override
                protected J.MethodInvocation doVisitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                    J.MethodInvocation mi = super.doVisitMethodInvocation(method, ctx);
                    if (mi.getArguments().isEmpty()) {
                        return mi;
                    }
                    Expression header = mi.getArguments().get(0);
                    Expression renamed = rename(header);
                    if (renamed != header && isSetter(mi)) {
                        return mi.withArguments(ListUtils.mapFirst(mi.getArguments(), a -> renamed));
                    }
                    // removeHeader(name), removeHeaders(pattern, excludePatterns...): the arguments that name the header
                    if (options.removeHeaderComment != null
                        && (messageRemoveHeader.matches(mi) || dslRemoveHeader.matches(mi)
                            || messageRemoveHeaders.matches(mi) || dslRemoveHeaders.matches(mi))
                        && mi.getArguments().stream().anyMatch(a -> rename(a) != a) && fileSetsOldHeader()) {
                        List<Expression> flagged = ListUtils.map(mi.getArguments(),
                                a -> rename(a) != a ? ReviewComment.java(a, options.removeHeaderComment) : a);
                        return flagged == mi.getArguments() ? mi : mi.withArguments(flagged);
                    }
                    return mi;
                }

                private boolean isSetter(J.MethodInvocation mi) {
                    return messageSetHeader.matches(mi) || dslSetHeader.matches(mi);
                }

                /** Whether the file, as it was before this recipe, sets the old header. */
                private boolean fileSetsOldHeader() {
                    J.CompilationUnit cu = getCursor().firstEnclosing(J.CompilationUnit.class);
                    AtomicBoolean found = new AtomicBoolean();
                    if (cu != null) {
                        new JavaIsoVisitor<AtomicBoolean>() {
                            @Override
                            public J.MethodInvocation visitMethodInvocation(J.MethodInvocation m, AtomicBoolean f) {
                                if (!m.getArguments().isEmpty() && isSetter(m)
                                    && rename(m.getArguments().get(0)) != m.getArguments().get(0)) {
                                    f.set(true);
                                }
                                return super.visitMethodInvocation(m, f);
                            }
                        }.visit(cu, found);
                    }
                    return found.get();
                }

                private Expression rename(Expression arg) {
                    if (arg instanceof J.Literal literal && literal.getValue() instanceof String value
                        && options.oldHeaderName.equalsIgnoreCase(value)) {
                        return literal.withValue(options.newHeaderName).withValueSource("\"" + options.newHeaderName + "\"");
                    }
                    if (options.constantClass != null && options.oldConstantName != null && options.newConstantName != null) {
                        if (arg instanceof J.FieldAccess fa && isOldConstant(fa.getName().getFieldType())) {
                            return fa.withName(fa.getName().withSimpleName(options.newConstantName)
                                    .withFieldType(withName(fa.getName().getFieldType())));
                        }
                        // a statically imported constant is left alone: its import would need the rename too
                    }
                    if (builderMethod != null && options.newHeaderNameBuilderMethod != null
                        && arg instanceof J.MethodInvocation call && builderMethod.matches(call)) {
                        return call.withName(call.getName().withSimpleName(options.newHeaderNameBuilderMethod));
                    }
                    return arg;
                }

                private boolean isOldConstant(JavaType.Variable field) {
                    return field != null && options.oldConstantName.equals(field.getName())
                           && field.getOwner() instanceof JavaType.FullyQualified owner
                           && options.constantClass.equals(owner.getFullyQualifiedName());
                }

                private JavaType.Variable withName(JavaType.Variable field) {
                    return field.withName(options.newConstantName);
                }
            });
        }
    }

    private static final class XmlRecipe extends Part {
        XmlRecipe(RenameHeaderWhenSet options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Rename a header where it is set in the XML DSL";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return Preconditions.check(RecipesUtil.camelXmlDslPrecondition(), new AbstractCamelXmlVisitor() {
                @Override
                public Xml.Tag doVisitTag(Xml.Tag tag, ExecutionContext ctx) {
                    Xml.Tag t = super.doVisitTag(tag, ctx);
                    if (options.removeHeaderComment != null) {
                        t = ReviewComment.xmlChildren(t, child -> removesOldHeader(child)
                                && setsOldHeader(getCursor().firstEnclosing(Xml.Document.class)),
                                options.removeHeaderComment);
                    }
                    if (!"setHeader".equals(ReviewComment.localName(t)) || !hasOldName(t)) {
                        return t;
                    }
                    return t.withAttributes(ListUtils.map(t.getAttributes(), attr ->
                            "name".equals(attr.getKeyAsString()) && options.oldHeaderName.equalsIgnoreCase(attr.getValueAsString())
                                    ? attr.withValue(new Xml.Attribute.Value(attr.getValue().getId(), "", Markers.EMPTY,
                                            attr.getValue().getQuote(), options.newHeaderName))
                                    : attr));
                }

                /** {@code <removeHeader name="old">}, or {@code <removeHeaders pattern="old">} / {@code excludePattern="old"}. */
                private boolean removesOldHeader(Xml.Tag t) {
                    String step = ReviewComment.localName(t);
                    return ("removeHeader".equals(step) || "removeHeaders".equals(step))
                           && t.getAttributes().stream().anyMatch(attr -> isNameKey(step, attr.getKeyAsString())
                                   && options.oldHeaderName.equalsIgnoreCase(attr.getValueAsString()));
                }

                private boolean hasOldName(Xml.Tag t) {
                    return t.getAttributes().stream().anyMatch(attr -> "name".equals(attr.getKeyAsString())
                                                                       && options.oldHeaderName.equalsIgnoreCase(attr.getValueAsString()));
                }

                /** Whether the document, as it was before this recipe, sets the old header. */
                private boolean setsOldHeader(Xml.Document document) {
                    return document != null && setsOldHeader(document.getRoot());
                }

                private boolean setsOldHeader(Xml.Tag t) {
                    return "setHeader".equals(ReviewComment.localName(t)) && hasOldName(t)
                           || t.getChildren().stream().anyMatch(this::setsOldHeader);
                }
            });
        }
    }

    private static final class YamlRecipe extends Part {
        YamlRecipe(RenameHeaderWhenSet options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Rename a header where it is set in the YAML DSL";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            String comment = options.removeHeaderComment == null ? "" : options.removeHeaderComment;
            String oldName = Pattern.quote(options.oldHeaderName);
            // in a flow scalar: the value of a name, pattern or excludePattern key right after { or a comma
            Pattern flowName = Pattern.compile(
                    "(?i)[{,]\\s*[\"']?(?:name|pattern|excludePattern)[\"']?\\s*:\\s*([\"']?)" + oldName + "\\1\\s*[,}]");
            // a step in a flow scalar: removeHeader(s): old, or removeHeader(s): {..., name: old, ...}
            Pattern flowStep = Pattern.compile("(?i)\\bremoveHeaders?[\"']?\\s*:\\s*(?:([\"']?)" + oldName + "\\1\\s*[,}\\]]"
                                               + "|\\{(?:[^{}]*?,)?\\s*[\"']?(?:name|pattern|excludePattern)[\"']?\\s*:\\s*([\"']?)"
                                               + oldName + "\\2\\s*[,}])");
            return Preconditions.check(RecipesUtil.camelYamlDslPrecondition(), new ReviewComment.YamlVisitor(comment) {
                /** The removals of the old header found in the file being visited, flagged or not. */
                private int removals;

                /** Puts the comment at the top of the file when a removal did not get one in front of it. */
                @Override
                public Yaml.Documents visitDocuments(Yaml.Documents documents, ExecutionContext ctx) {
                    removals = 0;
                    Yaml.Documents d = super.visitDocuments(documents, ctx);
                    if (removals == 0 || d.getDocuments().isEmpty()) {
                        return d;
                    }
                    long comments = d.printAll().split(Pattern.quote(ReviewComment.key(comment) + ":"), -1).length - 1;
                    if (removals <= comments) {
                        return d;
                    }
                    return d.withDocuments(ListUtils.mapFirst(d.getDocuments(),
                            first -> first.withPrefix("#" + comment + "\n" + first.getPrefix())));
                }

                @Override
                public Yaml.Mapping.Entry doVisitMappingEntry(Yaml.Mapping.Entry entry, ExecutionContext ctx) {
                    Yaml.Mapping.Entry e = super.doVisitMappingEntry(entry, ctx);
                    if ("name".equals(e.getKey().getValue()) && e.getValue() instanceof Yaml.Scalar scalar
                        && options.oldHeaderName.equalsIgnoreCase(scalar.getValue()) && "setHeader".equals(enclosingKey())) {
                        return e.withValue(scalar.withValue(options.newHeaderName));
                    }
                    if (options.removeHeaderComment != null && removesOldHeader(e)
                        && setsOldHeader(getCursor().firstEnclosing(Yaml.Documents.class))) {
                        removals++;
                        return flag(e);
                    }
                    return e;
                }

                /** Steps in a scalar the parser did not split, such as {@code - {removeHeader: x}}: counted, not flagged. */
                @Override
                public Yaml.Scalar visitScalar(Yaml.Scalar scalar, ExecutionContext ctx) {
                    Yaml.Scalar s = super.visitScalar(scalar, ctx);
                    String value = s.getValue().trim();
                    if (options.removeHeaderComment != null && (value.startsWith("{") || value.startsWith("["))) {
                        long found = flowStep.matcher(value).results().count();
                        if (found > 0 && setsOldHeader(getCursor().firstEnclosing(Yaml.Documents.class))) {
                            removals += (int) found;
                        }
                    }
                    return s;
                }

                /**
                 * removeHeader of the old header ({@code name: x}, {@code removeHeader: x}, a flow mapping
                 * {@code {name: x}} parsed as one scalar), or removeHeaders with it as pattern or excludePattern.
                 */
                private boolean removesOldHeader(Yaml.Mapping.Entry e) {
                    String step = e.getKey().getValue();
                    if (!"removeHeader".equals(step) && !"removeHeaders".equals(step)) {
                        return false;
                    }
                    if (e.getValue() instanceof Yaml.Mapping mapping) {
                        return mapping.getEntries().stream().anyMatch(n -> isNameKey(step, n.getKey().getValue())
                                && n.getValue() instanceof Yaml.Scalar name && namesOldHeader(name));
                    }
                    return e.getValue() instanceof Yaml.Scalar scalar
                           && (namesOldHeader(scalar) || scalar.getValue().trim().startsWith("{")
                                                         && flowName.matcher(scalar.getValue()).find());
                }

                /** A scalar with the old header name, also in a folded or literal block ({@code >-}, {@code |}). */
                private boolean namesOldHeader(Yaml.Scalar scalar) {
                    String value = scalar.getValue();
                    if (scalar.getStyle() == Yaml.Scalar.Style.FOLDED || scalar.getStyle() == Yaml.Scalar.Style.LITERAL) {
                        value = value.replaceFirst("^[>|]?[-+]?\\d*", "");
                    }
                    return options.oldHeaderName.equalsIgnoreCase(value.trim());
                }

                /** Whether the YAML documents, as they were before this recipe, set the old header. */
                private boolean setsOldHeader(Yaml.Documents documents) {
                    AtomicBoolean found = new AtomicBoolean();
                    if (documents != null) {
                        new YamlIsoVisitor<AtomicBoolean>() {
                            @Override
                            public Yaml.Mapping.Entry visitMappingEntry(Yaml.Mapping.Entry entry, AtomicBoolean f) {
                                if ("setHeader".equals(entry.getKey().getValue())
                                    && entry.getValue() instanceof Yaml.Mapping mapping
                                    && mapping.getEntries().stream().anyMatch(n -> "name".equals(n.getKey().getValue())
                                            && n.getValue() instanceof Yaml.Scalar value
                                            && options.oldHeaderName.equalsIgnoreCase(value.getValue()))) {
                                    f.set(true);
                                }
                                return super.visitMappingEntry(entry, f);
                            }
                        }.visit(documents, found);
                    }
                    return found.get();
                }

                /** Key of the nearest mapping entry enclosing the current one ({@code setHeader} for its name). */
                private String enclosingKey() {
                    Cursor c = getCursor().getParent();
                    while (c != null) {
                        if (c.getValue() instanceof Yaml.Mapping.Entry parent) {
                            return parent.getKey().getValue();
                        }
                        c = c.getParent();
                    }
                    return null;
                }
            });
        }
    }
}
