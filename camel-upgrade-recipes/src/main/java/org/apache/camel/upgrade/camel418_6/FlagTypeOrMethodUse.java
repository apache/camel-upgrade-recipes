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

import org.apache.camel.upgrade.AbstractCamelJavaVisitor;
import org.apache.camel.upgrade.AbstractCamelXmlVisitor;
import org.apache.camel.upgrade.RecipesUtil;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.Validated;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.TypeTree;
import org.openrewrite.java.tree.TypeUtils;
import org.openrewrite.xml.tree.Xml;
import org.openrewrite.yaml.tree.Yaml;

/**
 * Adds a review comment where code creates an instance of a type or calls a method, for a change that depends on
 * runtime data or on the deployment, so that no rewrite is safe: for example the storage format of
 * {@code RedisAggregationRepository}, or the deprecated two-argument {@code NettyPayloadHelper.setIn/setOut}.
 * <p>
 * The type is flagged where Java code instantiates it, at a {@code <bean class="...">} (Spring XML) or
 * {@code <bean type="...">} (Camel XML DSL), and at a {@code type:} of the Camel YAML DSL {@code beans}. The method
 * is flagged where Java code calls it. When the class is not on the classpath of the recipe run, the Java code is
 * matched by its simple name and its import.
 */
public class FlagTypeOrMethodUse extends Recipe {

    @Option(displayName = "Fully qualified type name", description = "The type to flag where it is instantiated.",
            example = "org.apache.camel.component.redis.processor.aggregate.RedisAggregationRepository", required = false)
    String fullyQualifiedTypeName;

    @Option(displayName = "Method pattern", description = "The method to flag where it is called.",
            example = "org.apache.camel.component.netty.NettyPayloadHelper setIn(org.apache.camel.Exchange, Object)",
            required = false)
    String methodPattern;

    @Option(displayName = "Comment",
            description = "The review comment. It starts with the JIRA key, which identifies a comment already added.",
            example = " CAMEL-27225: review the storage format of this repository.")
    String comment;

    public FlagTypeOrMethodUse() {
    }

    public void setFullyQualifiedTypeName(String fullyQualifiedTypeName) {
        this.fullyQualifiedTypeName = fullyQualifiedTypeName;
    }

    public void setMethodPattern(String methodPattern) {
        this.methodPattern = methodPattern;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    @Override
    public String getDisplayName() {
        return "Flag the use of a type or a method";
    }

    @Override
    public String getDescription() {
        return "Adds a review comment where Java code instantiates the type or calls the method, and where an XML or "
               + "YAML bean declares the type.";
    }

    @Override
    public Validated<Object> validate() {
        return super.validate().and(ReviewComment.validateComment(comment))
                .and(Validated.test("fullyQualifiedTypeName", "or methodPattern must be set", fullyQualifiedTypeName,
                        t -> t != null || methodPattern != null))
                // matchesUntyped splits the pattern at the space between the type and the method
                .and(Validated.test("methodPattern", "must separate the type and the method with a space, not '#'",
                        methodPattern, p -> p == null || (p.trim().indexOf(' ') > 0 && !p.contains("#"))));
    }

    @Override
    public List<Recipe> getRecipeList() {
        return fullyQualifiedTypeName == null
                ? List.of(new JavaRecipe(this))
                : Arrays.asList(new JavaRecipe(this), new XmlRecipe(this), new YamlRecipe(this));
    }

    boolean isFlaggedTypeName(String value) {
        return value != null && (value.equals(fullyQualifiedTypeName) || value.equals("#class:" + fullyQualifiedTypeName));
    }

    private abstract static class Part extends Recipe {
        final FlagTypeOrMethodUse options;

        Part(FlagTypeOrMethodUse options) {
            this.options = options;
        }

        @Override
        public String getDescription() {
            return options.getDescription();
        }
    }

    private static final class JavaRecipe extends Part {
        JavaRecipe(FlagTypeOrMethodUse options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Flag the use of a type or a method in Java";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return new AbstractCamelJavaVisitor() {
                private final MethodMatcher method = options.methodPattern == null
                        ? null : new MethodMatcher(options.methodPattern);

                @Override
                protected J.NewClass doVisitNewClass(J.NewClass newClass, ExecutionContext ctx) {
                    J.NewClass nc = super.doVisitNewClass(newClass, ctx);
                    if (options.fullyQualifiedTypeName != null && isFlaggedType(nc)) {
                        return ReviewComment.java(nc, options.comment);
                    }
                    return nc;
                }

                @Override
                protected J.MethodInvocation doVisitMethodInvocation(J.MethodInvocation invocation, ExecutionContext ctx) {
                    J.MethodInvocation mi = super.doVisitMethodInvocation(invocation, ctx);
                    if (method != null && (method.matches(mi) || matchesUntyped(mi))) {
                        return ReviewComment.java(mi, options.comment);
                    }
                    return mi;
                }

                private boolean isFlaggedType(J.NewClass nc) {
                    if (nc.getType() != null && !(nc.getType() instanceof JavaType.Unknown)) {
                        return TypeUtils.isOfClassType(nc.getType(), options.fullyQualifiedTypeName);
                    }
                    TypeTree clazz = nc.getClazz();
                    return clazz instanceof J.Identifier id
                           && options.fullyQualifiedTypeName.endsWith("." + id.getSimpleName())
                           && ReviewComment.imports(getCursor(), options.fullyQualifiedTypeName);
                }

                /**
                 * A static call with as many arguments as the pattern, on the simple name of the imported declaring
                 * type, on its fully qualified name, or statically imported.
                 */
                private boolean matchesUntyped(J.MethodInvocation mi) {
                    // depending on the JDK, a call that does not resolve has no type, or one without its parameters
                    JavaType.Method type = mi.getMethodType();
                    if (type != null && type.getParameterTypes().size() == mi.getArguments().size()) {
                        return false;
                    }
                    String pattern = options.methodPattern.trim();
                    int space = pattern.indexOf(' ');
                    int open = pattern.indexOf('(');
                    String declaringType = pattern.substring(0, space);
                    String name = pattern.substring(space + 1, open).trim();
                    String args = pattern.substring(open + 1, pattern.lastIndexOf(')')).trim();
                    if (args.contains("..")) {
                        return false;
                    }
                    long arity = args.isEmpty() ? 0 : args.split(",").length;
                    long actual = mi.getArguments().stream().filter(a -> !(a instanceof J.Empty)).count();
                    if (!name.equals(mi.getSimpleName()) || arity != actual) {
                        return false;
                    }
                    if (mi.getSelect() == null) {
                        return ReviewComment.importsStatic(getCursor(), declaringType, name);
                    }
                    if (mi.getSelect() instanceof J.Identifier select) {
                        return declaringType.endsWith("." + select.getSimpleName())
                               && ReviewComment.imports(getCursor(), declaringType);
                    }
                    return declaringType.equals(qualifiedName(mi.getSelect()));
                }

                private String qualifiedName(Expression expression) {
                    if (expression instanceof J.Identifier id) {
                        return id.getSimpleName();
                    }
                    if (expression instanceof J.FieldAccess fa) {
                        String target = qualifiedName(fa.getTarget());
                        return target == null ? null : target + "." + fa.getSimpleName();
                    }
                    return null;
                }
            };
        }
    }

    private static final class XmlRecipe extends Part {
        XmlRecipe(FlagTypeOrMethodUse options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Flag a bean of a type in XML";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            // not limited to the Camel XML DSL: the bean may be in a Spring XML file of its own
            return new AbstractCamelXmlVisitor() {
                @Override
                public Xml.Tag doVisitTag(Xml.Tag tag, ExecutionContext ctx) {
                    Xml.Tag t = super.doVisitTag(tag, ctx);
                    return ReviewComment.xmlChildren(t, child -> "bean".equals(ReviewComment.localName(child))
                            && child.getAttributes().stream().anyMatch(attr ->
                                    ("class".equals(attr.getKeyAsString()) || "type".equals(attr.getKeyAsString()))
                                    && options.isFlaggedTypeName(attr.getValueAsString())),
                            options.comment);
                }
            };
        }
    }

    private static final class YamlRecipe extends Part {
        YamlRecipe(FlagTypeOrMethodUse options) {
            super(options);
        }

        @Override
        public String getDisplayName() {
            return "Flag a bean of a type in the YAML DSL";
        }

        @Override
        public TreeVisitor<?, ExecutionContext> getVisitor() {
            return Preconditions.check(RecipesUtil.camelYamlDslPrecondition(), new ReviewComment.YamlVisitor(options.comment) {
                @Override
                public Yaml.Mapping.Entry doVisitMappingEntry(Yaml.Mapping.Entry entry, ExecutionContext ctx) {
                    Yaml.Mapping.Entry e = super.doVisitMappingEntry(entry, ctx);
                    if ("type".equals(e.getKey().getValue()) && e.getValue() instanceof Yaml.Scalar scalar
                        && options.isFlaggedTypeName(scalar.getValue())) {
                        return flag(e);
                    }
                    return e;
                }
            });
        }
    }
}
