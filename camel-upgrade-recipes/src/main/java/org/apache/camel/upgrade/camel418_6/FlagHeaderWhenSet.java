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
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.xml.tree.Xml;
import org.openrewrite.yaml.tree.Yaml;

/**
 * Adds a review comment where a route sets one of the given headers: {@code setHeader} in the Java DSL and on a
 * {@code Message}, {@code <setHeader name="...">} in the XML DSL and {@code setHeader: name:} in the YAML DSL. Reads
 * of the headers are left alone.
 * <p>
 * For a header that a component now ignores unless an option allows it, where adding the option would undo the
 * reason of the change, for example the JAXB part class header ({@code allowPartClassFromHeader}) or the SMPP
 * credential headers ({@code allowSystemIdAndPasswordFromHeaders}). In the Java DSL the header may be a string
 * literal or a constant of {@code constantClass}; a statically imported constant is not recognised.
 */
public class FlagHeaderWhenSet extends Recipe {

    @Option(displayName = "Header names", description = "The header names to flag where a route sets them.",
            example = "[CamelJaxbPartClass, CamelJaxbPartNamespace]")
    List<String> headerNames;

    @Option(displayName = "Constant class", description = "Fully qualified class of the header constants.",
            example = "org.apache.camel.converter.jaxb.JaxbConstants", required = false)
    String constantClass;

    @Option(displayName = "Constant names", description = "The constants of constantClass holding the header names.",
            example = "[JAXB_PART_CLASS, JAXB_PART_NAMESPACE]", required = false)
    List<String> constantNames;

    @Option(displayName = "Comment",
            description = "The review comment. It starts with the JIRA key, which identifies a comment already added.",
            example = " CAMEL-27052: the JAXB data format ignores this header unless allowPartClassFromHeader=true.")
    String comment;

    public FlagHeaderWhenSet() {
    }

    public void setHeaderNames(List<String> headerNames) {
        this.headerNames = headerNames;
    }

    public void setConstantClass(String constantClass) {
        this.constantClass = constantClass;
    }

    public void setConstantNames(List<String> constantNames) {
        this.constantNames = constantNames;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    @Override
    public String getDisplayName() {
        return "Flag a Camel header where it is set";
    }

    @Override
    public String getDescription() {
        return "Adds a review comment where setHeader of the Java, XML and YAML DSLs or Message.setHeader sets one of "
               + "the given headers.";
    }

    @Override
    public Validated<Object> validate() {
        return super.validate().and(ReviewComment.validateComment(comment));
    }

    @Override
    public List<Recipe> getRecipeList() {
        return Arrays.asList(new JavaRecipe(this), new XmlRecipe(this), new YamlRecipe(this));
    }

    private abstract static class Part extends Recipe {
        final FlagHeaderWhenSet options;

        Part(FlagHeaderWhenSet options) {
            this.options = options;
        }

        @Override
        public String getDescription() {
            return options.getDescription();
        }
    }

    private static final class JavaRecipe extends Part {
        JavaRecipe(FlagHeaderWhenSet options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Flag a header where it is set in Java";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return RecipesUtil.newVisitor(new AbstractCamelJavaVisitor() {
                // matchOverrides=true: also DefaultMessage and the other Message implementations
                private final MethodMatcher messageSetHeader
                        = new MethodMatcher("org.apache.camel.Message setHeader(String, Object)", true);
                // matchOverrides=true: the DSL method is invoked on ProcessorDefinition subtypes (RouteDefinition, ...)
                private final MethodMatcher dslSetHeader
                        = new MethodMatcher("org.apache.camel.model.ProcessorDefinition setHeader(String, ..)", true);

                @Override
                protected J.MethodInvocation doVisitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                    J.MethodInvocation mi = super.doVisitMethodInvocation(method, ctx);
                    if (mi.getArguments().isEmpty()
                        || !(messageSetHeader.matches(mi) || dslSetHeader.matches(mi) || isUntypedSetHeader(mi))) {
                        return mi;
                    }
                    Expression header = mi.getArguments().get(0);
                    if (!isFlaggedHeader(header)) {
                        return mi;
                    }
                    Expression flagged = ReviewComment.java(header, options.comment);
                    return flagged == header ? mi : mi.withArguments(ListUtils.mapFirst(mi.getArguments(), a -> flagged));
                }

                /**
                 * A setHeader call the parser could not attribute, for example because its first argument is a
                 * constant of a component that is not on the classpath of the recipe run, which also leaves the
                 * calls chained after it without a type. Depending on the JDK the call then has no type, or one
                 * without its parameters. Only a comment is added, so matching the name is enough.
                 */
                private boolean isUntypedSetHeader(J.MethodInvocation mi) {
                    JavaType.Method type = mi.getMethodType();
                    return "setHeader".equals(mi.getSimpleName()) && mi.getArguments().size() == 2
                           && (type == null || type.getParameterTypes().size() != 2);
                }

                private boolean isFlaggedHeader(Expression arg) {
                    if (arg instanceof J.Literal literal) {
                        return literal.getValue() instanceof String value && options.headerNames.contains(value);
                    }
                    if (options.constantClass == null || options.constantNames == null
                        || !(arg instanceof J.FieldAccess fa) || !options.constantNames.contains(fa.getSimpleName())) {
                        return false;
                    }
                    JavaType.Variable field = fa.getName().getFieldType();
                    if (field != null && field.getOwner() instanceof JavaType.FullyQualified owner
                        && options.constantClass.equals(owner.getFullyQualifiedName())) {
                        return true;
                    }
                    // the component may not be on the classpath of the recipe run, and how the parser then types the
                    // field depends on the JDK: fall back on the simple name of the class and its import
                    return fa.getTarget() instanceof J.Identifier target
                           && options.constantClass.endsWith("." + target.getSimpleName())
                           && ReviewComment.imports(getCursor(), options.constantClass);
                }
            });
        }
    }

    private static final class XmlRecipe extends Part {
        XmlRecipe(FlagHeaderWhenSet options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Flag a header where it is set in the XML DSL";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return Preconditions.check(RecipesUtil.camelXmlDslPrecondition(), new AbstractCamelXmlVisitor() {
                @Override
                public Xml.Tag doVisitTag(Xml.Tag tag, ExecutionContext ctx) {
                    Xml.Tag t = super.doVisitTag(tag, ctx);
                    return ReviewComment.xmlChildren(t, child -> "setHeader".equals(ReviewComment.localName(child))
                            && child.getAttributes().stream().anyMatch(attr -> "name".equals(attr.getKeyAsString())
                                    && options.headerNames.contains(attr.getValueAsString())),
                            options.comment);
                }
            });
        }
    }

    private static final class YamlRecipe extends Part {
        YamlRecipe(FlagHeaderWhenSet options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Flag a header where it is set in the YAML DSL";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return Preconditions.check(RecipesUtil.camelYamlDslPrecondition(), new ReviewComment.YamlVisitor(options.comment) {
                @Override
                public Yaml.Mapping.Entry doVisitMappingEntry(Yaml.Mapping.Entry entry, ExecutionContext ctx) {
                    Yaml.Mapping.Entry e = super.doVisitMappingEntry(entry, ctx);
                    if ("name".equals(e.getKey().getValue()) && e.getValue() instanceof Yaml.Scalar scalar
                        && options.headerNames.contains(scalar.getValue()) && "setHeader".equals(enclosingKey())) {
                        return flag(e);
                    }
                    // a flow mapping, setHeader: {name: x, constant: y}, is parsed as one scalar
                    if ("setHeader".equals(e.getKey().getValue()) && e.getValue() instanceof Yaml.Scalar scalar
                        && options.headerNames.stream().anyMatch(name -> flowMappingNames(scalar.getValue(), name))) {
                        return flag(e);
                    }
                    return e;
                }

                private boolean flowMappingNames(String value, String headerName) {
                    String trimmed = value.trim();
                    return trimmed.startsWith("{") && Pattern.compile(
                            "[{,]\\s*name\\s*:\\s*([\"']?)" + Pattern.quote(headerName) + "\\1\\s*[,}]").matcher(trimmed).find();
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
