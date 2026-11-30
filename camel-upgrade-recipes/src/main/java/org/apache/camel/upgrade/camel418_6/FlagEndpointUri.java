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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JContainer;
import org.openrewrite.java.tree.JRightPadded;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.xml.tree.Xml;
import org.openrewrite.yaml.YamlIsoVisitor;
import org.openrewrite.yaml.tree.Yaml;

/**
 * Adds a review comment where an endpoint uri written in one of the given EIPs matches a pattern, unless another
 * pattern is found in the same EIP: for example a {@code #class:} option value in a {@code toD} uri, or a
 * {@code webhook:whatsapp:} consumer without {@code webhookSecret}.
 * <p>
 * The uri is the string literal passed to the EIP method of the Java DSL, directly, through {@code simple("...")} or
 * {@code constant("...")}, or to {@code uri(...)} called on it ({@code toD().uri("...")}); the {@code uri} attribute
 * or the {@code <simple>} / {@code <constant>} expression of the EIP element of the XML DSL; the {@code uri},
 * {@code simple}, {@code constant} or {@code expression} value, the {@code parameters} (as {@code name=value}), or the
 * value of the shorthand form ({@code toD: "..."}) under the EIP entry of the YAML DSL. The exclusion is looked for in
 * the same places. Only literal text is checked: a uri built by code or taken from a property is not.
 * <p>
 * Limits: OpenRewrite parses a YAML flow mapping ({@code {uri: x, parameters: {...}}}) as one scalar, which is checked
 * as a whole; a YAML entry on the first line of a file has no line to put the comment on; and in an XML document the
 * EIP elements are matched by their local name.
 */
public class FlagEndpointUri extends Recipe {

    @Option(displayName = "EIPs", description = "Names of the EIPs whose uri is checked, as in the Java, XML and YAML DSLs.",
            example = "[toD, enrich, pollEnrich, wireTap]")
    List<String> eips;

    @Option(displayName = "Uri pattern", description = "Regular expression found in the uri to flag.",
            example = "[?&][^=&]+=#(class|property):")
    String uriPattern;

    @Option(displayName = "Unless pattern",
            description = "Regular expression that, found anywhere in the same EIP, means the uri is not flagged.",
            example = "webhookSecret|webhookVerification", required = false)
    String unlessPattern;

    @Option(displayName = "Comment",
            description = "The review comment. It starts with the JIRA key, which identifies a comment already added.",
            example = " CAMEL-27160: review the option values of this dynamic endpoint.")
    String comment;

    public FlagEndpointUri() {
    }

    public void setEips(List<String> eips) {
        this.eips = eips;
    }

    public void setUriPattern(String uriPattern) {
        this.uriPattern = uriPattern;
    }

    public void setUnlessPattern(String unlessPattern) {
        this.unlessPattern = unlessPattern;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    @Override
    public String getDisplayName() {
        return "Flag an endpoint uri of an EIP";
    }

    @Override
    public String getDescription() {
        return "Adds a review comment where an endpoint uri written in one of the given EIPs of the Java, XML or YAML "
               + "DSL matches a pattern, unless another pattern is found in the same EIP.";
    }

    @Override
    public Validated<Object> validate() {
        return super.validate().and(ReviewComment.validateComment(comment));
    }

    @Override
    public List<Recipe> getRecipeList() {
        return Arrays.asList(new JavaRecipe(this), new XmlRecipe(this), new YamlRecipe(this));
    }

    // the keys holding a uri, and the keys of the mappings that may sit between them and the EIP
    private static final List<String> URI_KEYS = List.of("uri", "simple", "constant", "expression");
    private static final List<String> EXPRESSION_KEYS = List.of("simple", "constant", "expression");

    boolean matchesUri(String value) {
        return value != null && Pattern.compile(uriPattern).matcher(value).find();
    }

    boolean matchesUnless(String value) {
        return unlessPattern != null && value != null && Pattern.compile(unlessPattern).matcher(value).find();
    }

    private abstract static class Part extends Recipe {
        final FlagEndpointUri options;

        Part(FlagEndpointUri options) {
            this.options = options;
        }

        @Override
        public String getDescription() {
            return options.getDescription();
        }
    }

    private static final class JavaRecipe extends Part {
        JavaRecipe(FlagEndpointUri options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Flag an endpoint uri of an EIP in Java";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return RecipesUtil.newVisitor(new AbstractCamelJavaVisitor() {
                @Override
                protected J.Literal doVisitLiteral(J.Literal literal, ExecutionContext ctx) {
                    J.Literal l = super.doVisitLiteral(literal, ctx);
                    if (!(l.getValue() instanceof String value) || !options.matchesUri(value)) {
                        return l;
                    }
                    J.MethodInvocation eip = enclosingEip();
                    if (eip == null || (options.unlessPattern != null && literals(eip).stream().anyMatch(options::matchesUnless))) {
                        return l;
                    }
                    return ReviewComment.java(l, options.comment);
                }

                /**
                 * The EIP call the literal is the uri of: the literal is (in) the first argument of the EIP method, of
                 * simple() or constant() passed to it, or of uri() called on it. A literal anywhere else, such as in a
                 * lambda, an anonymous class, another call passed to the EIP (an aggregation strategy) or a later
                 * argument (the variable names of toD), is not its uri.
                 */
                private J.MethodInvocation enclosingEip() {
                    Object child = null;
                    Object grandChild = null;
                    boolean inExpression = false;
                    for (Cursor c = getCursor().getParent(); c != null; c = c.getParent()) {
                        Object value = c.getValue();
                        if (value instanceof J.Lambda || value instanceof J.Block || value instanceof J.NewClass
                            || value instanceof J.MemberReference) {
                            return null;
                        }
                        if (value instanceof J.MethodInvocation mi) {
                            if (!(child instanceof JContainer) || !(grandChild instanceof JRightPadded<?> argument)
                                || mi.getArguments().isEmpty() || argument.getElement() != mi.getArguments().get(0)) {
                                return null;
                            }
                            if (isEip(mi)) {
                                return mi;
                            }
                            if ("uri".equals(mi.getSimpleName()) && mi.getSelect() instanceof J.MethodInvocation eip
                                && isEip(eip)) {
                                return eip;
                            }
                            if (inExpression || !("simple".equals(mi.getSimpleName()) || "constant".equals(mi.getSimpleName()))) {
                                return null;
                            }
                            inExpression = true;
                        }
                        grandChild = child;
                        child = value;
                    }
                    return null;
                }

                /** An EIP of the Camel DSL: the name matches, and the method is Camel's when the call has a type. */
                private boolean isEip(J.MethodInvocation mi) {
                    if (!options.eips.contains(mi.getSimpleName())) {
                        return false;
                    }
                    JavaType.Method type = mi.getMethodType();
                    return type == null || type.getDeclaringType().getFullyQualifiedName().startsWith("org.apache.camel.");
                }

                private List<String> literals(J.MethodInvocation eip) {
                    List<String> found = new ArrayList<>();
                    JavaIsoVisitor<List<String>> collector = new JavaIsoVisitor<>() {
                        @Override
                        public J.Literal visitLiteral(J.Literal literal, List<String> acc) {
                            if (literal.getValue() instanceof String value) {
                                acc.add(value);
                            }
                            return literal;
                        }
                    };
                    eip.getArguments().forEach(arg -> collector.visit(arg, found));
                    return found;
                }
            });
        }
    }

    private static final class XmlRecipe extends Part {
        XmlRecipe(FlagEndpointUri options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Flag an endpoint uri of an EIP in the XML DSL";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return Preconditions.check(RecipesUtil.camelXmlDslPrecondition(), new AbstractCamelXmlVisitor() {
                @Override
                public Xml.Tag doVisitTag(Xml.Tag tag, ExecutionContext ctx) {
                    Xml.Tag t = super.doVisitTag(tag, ctx);
                    return ReviewComment.xmlChildren(t, this::isFlagged, options.comment);
                }

                private boolean isFlagged(Xml.Tag eip) {
                    if (!options.eips.contains(ReviewComment.localName(eip))) {
                        return false;
                    }
                    List<String> values = new ArrayList<>();
                    eip.getAttributes().stream().filter(attr -> "uri".equals(attr.getKeyAsString()))
                            .forEach(attr -> values.add(attr.getValueAsString()));
                    // the expression of the EIP, such as <simple>...</simple>
                    for (Xml.Tag child : eip.getChildren()) {
                        String name = ReviewComment.localName(child);
                        if (child.getChildren().isEmpty() && ("simple".equals(name) || "constant".equals(name))) {
                            child.getValue().ifPresent(values::add);
                        }
                    }
                    return values.stream().anyMatch(options::matchesUri) && values.stream().noneMatch(options::matchesUnless);
                }
            });
        }
    }

    private static final class YamlRecipe extends Part {
        YamlRecipe(FlagEndpointUri options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Flag an endpoint uri of an EIP in the YAML DSL";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return Preconditions.check(RecipesUtil.camelYamlDslPrecondition(), new ReviewComment.YamlVisitor(options.comment) {
                @Override
                public Yaml.Mapping.Entry doVisitMappingEntry(Yaml.Mapping.Entry entry, ExecutionContext ctx) {
                    Yaml.Mapping.Entry e = super.doVisitMappingEntry(entry, ctx);
                    if (!(e.getValue() instanceof Yaml.Scalar scalar)) {
                        return e;
                    }
                    String key = e.getKey().getValue();
                    Yaml.Mapping.Entry eip;
                    String uri;
                    if (options.eips.contains(key)) {
                        // the shorthand form: toD: "..."
                        eip = e;
                        uri = scalar.getValue();
                    } else if (URI_KEYS.contains(key)) {
                        eip = enclosingEip(false);
                        uri = scalar.getValue();
                    } else {
                        eip = enclosingEip(true);
                        uri = key + "=" + scalar.getValue();
                    }
                    if (eip == null || !options.matchesUri(uri) || uriValues(eip).stream().anyMatch(options::matchesUnless)) {
                        return e;
                    }
                    return flag(e);
                }

                /**
                 * The EIP entry the current entry belongs to: the uri entries are directly under it (or under its
                 * expression), a parameter is in its parameters.
                 */
                private Yaml.Mapping.Entry enclosingEip(boolean parameter) {
                    Cursor c = getCursor().getParent();
                    boolean inParameters = false;
                    for (; c != null; c = c.getParent()) {
                        if (c.getValue() instanceof Yaml.Mapping.Entry parent) {
                            String key = parent.getKey().getValue();
                            if (options.eips.contains(key)) {
                                return !parameter || inParameters ? parent : null;
                            }
                            if (parameter && !inParameters && "parameters".equals(key)) {
                                inParameters = true;
                            } else if (parameter || !EXPRESSION_KEYS.contains(key)) {
                                return null;
                            }
                        }
                    }
                    return null;
                }

                /** The uri values and parameters of the EIP, not the steps or other options under it. */
                private List<String> uriValues(Yaml.Mapping.Entry eip) {
                    List<String> found = new ArrayList<>();
                    new YamlIsoVisitor<List<String>>() {
                        @Override
                        public Yaml.Mapping.Entry visitMappingEntry(Yaml.Mapping.Entry entry, List<String> acc) {
                            String key = entry.getKey().getValue();
                            if (entry.getValue() instanceof Yaml.Scalar value) {
                                if (entry == eip || URI_KEYS.contains(key)) {
                                    acc.add(value.getValue());
                                } else if (getCursor().getParentOrThrow(2).getValue() instanceof Yaml.Mapping.Entry parent
                                           && "parameters".equals(parent.getKey().getValue())) {
                                    acc.add(key + "=" + value.getValue());
                                }
                                return entry;
                            }
                            if (entry != eip && !"parameters".equals(key) && !EXPRESSION_KEYS.contains(key)) {
                                return entry;
                            }
                            return super.visitMappingEntry(entry, acc);
                        }
                    }.visit(eip, found, getCursor().getParentOrThrow());
                    return found;
                }
            });
        }
    }
}
