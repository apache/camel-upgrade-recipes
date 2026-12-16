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
package org.apache.camel.upgrade.camel40.java;

import org.apache.camel.upgrade.AbstractCamelJavaVisitor;
import org.apache.camel.upgrade.RecipesUtil;
import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Recipe;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.internal.ListUtils;
import org.openrewrite.java.ChangeType;
import org.openrewrite.java.ImplementInterface;
import org.openrewrite.java.RemoveImplements;
import org.openrewrite.java.tree.*;
import org.openrewrite.marker.Markers;

import java.beans.SimpleBeanInfo;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Recipe migrating changes between Camel 3.x to 4.x, for more details see the
 * <a href="https://camel.apache.org/manual/camel-4-migration-guide.html#_api_changes">documentation</a>.
 */
public class CamelAPIsRecipe extends Recipe {

    private static final String MATCHER_CONTEXT_GET_ENDPOINT_MAP = "org.apache.camel.CamelContext getEndpointMap()";
    private static final String MATCHER_CONTEXT_GET_EXT = "org.apache.camel.CamelContext getExtension(java.lang.Class)";
    private static final String M_PRODUCER_TEMPLATE_ASYNC_CALLBACK = "org.apache.camel.ProducerTemplate asyncCallback(..)";
    private static final String M_CONTEXT_ADAPT = "org.apache.camel.CamelContext adapt(java.lang.Class)";
    private static final String M_CONTEXT_SET_DUMP_ROUTES = "org.apache.camel.CamelContext setDumpRoutes(java.lang.Boolean)";
    private static final String M_CONTEXT_IS_DUMP_ROUTES = "org.apache.camel.CamelContext isDumpRoutes()";
    private static final String M_EXCHANGE_ADAPT = "org.apache.camel.Exchange adapt(java.lang.Class)";
    private static final String M_EXCHANGE_GET_PROPERTY
            = "org.apache.camel.Exchange getProperty(org.apache.camel.ExchangePropertyKey)";
    private static final String M_EXCHANGE_REMOVE_PROPERTY
            = "org.apache.camel.Exchange removeProperty(org.apache.camel.ExchangePropertyKey)";
    private static final String M_EXCHANGE_SET_PROPERTY = "org.apache.camel.Exchange setProperty(..)";
    private static final String M_CATALOG_ARCHETYPE_AS_XML = "org.apache.camel.catalog.CamelCatalog archetypeCatalogAsXml()";

    @Override
    public String getDisplayName() {
        return "Camel API changes";
    }

    @Override
    public String getDescription() {
        return "Apache Camel API migration from version 3.20 or higher to 4.0. Removal of deprecated APIs.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return RecipesUtil.newVisitor(new AbstractCamelJavaVisitor() {

            //Cache for all methodInvocations CamelContext adapt(java.lang.Class).
            private Map<UUID, Tree> adaptCache = new HashMap<>();

            @Override
            protected J.Import doVisitImport(J.Import _import, ExecutionContext ctx) {
                J.Import im = super.doVisitImport(_import, ctx);

                //Removed Discard and DiscardOldest from org.apache.camel.util.concurrent.ThreadPoolRejectedPolicy.
                if (im.isStatic() && im.getTypeName().equals("org.apache.camel.util.concurrent.ThreadPoolRejectedPolicy") &&
                        im.getQualid() != null &&
                        ("Discard".equals(im.getQualid().getSimpleName()) ||
                                "DiscardOldest".equals(im.getQualid().getSimpleName()))) {
                    im = RecipesUtil.withMultilineComment(im, String.format(
                            "'ThreadPoolRejectedPolicy.%s' has been removed, consider using 'ThreadPoolRejectedPolicy.Abort'.",
                            im.getQualid().getSimpleName()));

                }
                //Removed org.apache.camel.builder.SimpleBuilder.
                // Was mostly used internally in Camel with the Java DSL in some situations.
                else if ("org.apache.camel.builder.SimpleBuilder".equals(im.getTypeName())) {
                    im = RecipesUtil.withMultilineComment(im, String.format(
                            "'%s' has been removed, (class was used internally).", SimpleBeanInfo.class.getCanonicalName()));

                }

                //Move the following class from org.apache.camel.api.management.mbean.BacklogTracerEventMessage in camel-management-api JAR to org.apache.camel.spi.BacklogTracerEventMessage in camel-api JAR.
                //
                // BacklogTracerEventMessage moved from `org.apache.camel.api.management.mbean.BacklogTracerEventMessage`
                // to  `org.apache.camel.spi.BacklogTracerEventMessage`
                doAfterVisit(
                        new ChangeType(
                                "org.apache.camel.api.management.mbean.BacklogTracerEventMessage",
                                "org.apache.camel.spi.BacklogTracerEventMessage", true).getVisitor());

                return im;
            }

            @Override
            protected J.ClassDeclaration doVisitClassDeclaration(J.ClassDeclaration classDecl, ExecutionContext ctx) {
                J.ClassDeclaration cd = super.doVisitClassDeclaration(classDecl, ctx);

                //Removed org.apache.camel.spi.OnCamelContextStart. Use org.apache.camel.spi.OnCamelContextStarting instead.
                if (cd.getImplements() != null && cd.getImplements().stream()
                        .anyMatch(f -> TypeUtils.isOfClassType(f.getType(), "org.apache.camel.spi.OnCamelContextStart"))) {

                    doAfterVisit(new ImplementInterface<ExecutionContext>(cd, "org.apache.camel.spi.OnCamelContextStarting"));
                    doAfterVisit(new RemoveImplements("org.apache.camel.spi.OnCamelContextStart", null).getVisitor());

                } //Removed org.apache.camel.spi.OnCamelContextStop. Use org.apache.camel.spi.OnCamelContextStopping instead.
                else if (cd.getImplements() != null && cd.getImplements().stream()
                        .anyMatch(f -> TypeUtils.isOfClassType(f.getType(), "org.apache.camel.spi.OnCamelContextStop"))) {

                    doAfterVisit(new ImplementInterface<ExecutionContext>(cd, "org.apache.camel.spi.OnCamelContextStopping"));
                    doAfterVisit(new RemoveImplements("org.apache.camel.spi.OnCamelContextStop", null).getVisitor());

                }
                return cd;
            }

            @Override
            protected J.FieldAccess doVisitFieldAccess(J.FieldAccess fieldAccess, ExecutionContext ctx) {
                J.FieldAccess fa = super.doVisitFieldAccess(fieldAccess, ctx);
                //The org.apache.camel.ExchangePattern has removed InOptionalOut.
                if ("InOptionalOut".equals(fieldAccess.getSimpleName()) && fa.getType() != null &&
                        fa.getType().isAssignableFrom(Pattern.compile("org.apache.camel.ExchangePattern"))) {
                    return fa.withName(new J.Identifier(
                            Tree.randomId(), fa.getPrefix(), Markers.EMPTY, Collections.emptyList(),
                            "/* " + fa.getSimpleName() + " has been removed */", fa.getType(), null));
                }

                if (("Discard".equals(fa.getSimpleName()) || "DiscardOldest".equals(fa.getSimpleName())) &&
                        fa.getType() != null && fa.getType().isAssignableFrom(
                        Pattern.compile("org.apache.camel.util.concurrent.ThreadPoolRejectedPolicy"))) {
                    fa = RecipesUtil.withMultilineComment(fa, String.format(
                            "'ThreadPoolRejectedPolicy.%s' has been removed, consider using 'ThreadPoolRejectedPolicy.Abort'.",
                            fa.getSimpleName()));

                }

                return fa;
            }

            @Override
            protected J.MethodDeclaration doVisitMethodDeclaration(J.MethodDeclaration method, ExecutionContext ctx) {
                J.MethodDeclaration md = super.doVisitMethodDeclaration(method, ctx);

                //Method 'configure' was removed from `org.apache.camel.main.MainListener`, consider using 'beforeConfigure' or 'afterConfigure'.
                if ("configure".equals(md.getSimpleName()) &&
                        JavaType.Primitive.Void == md.getReturnTypeExpression().getType() &&
                        md.getMethodType().getDeclaringType()
                                .isAssignableFrom(Pattern.compile("org.apache.camel.main.MainListener")) &&
                        !md.getParameters().isEmpty() &&
                        md.getParameters().size() == 1 &&
                        md.getParameters().get(0) instanceof J.VariableDeclarations &&
                        ((J.VariableDeclarations) md.getParameters().get(0)).getType()
                                .isAssignableFrom(Pattern.compile("org.apache.camel.CamelContext"))) {
                    md = RecipesUtil.withMultilineComment(md, String.format(
                            " Method '%s' was removed from `%s`, consider using 'beforeConfigure' or 'afterConfigure'. ",
                            md.getSimpleName(), "org.apache.camel.main.MainListener"));
                }

                return md;
            }

            @Override
            protected J.Annotation doVisitAnnotation(J.Annotation annotation, ExecutionContext ctx) {
                J.Annotation a = super.doVisitAnnotation(annotation, ctx);

                //Removed @FallbackConverter as you should use @Converter(fallback = true) instead.
                if (a.getType().toString().equals("org.apache.camel.FallbackConverter")) {
                    maybeAddImport("org.apache.camel.Converter", null, false);
                    maybeRemoveImport("org.apache.camel.FallbackConverter");

                    JavaType.ShallowClass converter = JavaType.ShallowClass.build("org.apache.camel.Converter");
                    return a.withAnnotationType(new J.Identifier(Tree.randomId(), a.getAnnotationType().getPrefix(),
                                    Markers.EMPTY, Collections.emptyList(), converter.getClassName(), converter, null))
                            .withArguments(fallbackConverterArguments(a));
                }
                //Removed uri attribute on @EndpointInject, @Produce, and @Consume as you should use value (default) instead.
                //For example @Produce(uri = "kafka:cheese") should be changed to @Produce("kafka:cheese")
                if (a.getType().toString().equals("org.apache.camel.EndpointInject") ||
                        a.getType().toString().equals("org.apache.camel.Produce") ||
                        a.getType().toString().equals("org.apache.camel.Consume")) {
                    return replaceUriWithValue(a);
                }
                // Removed label on @UriEndpoint as you should use category instead.
                else if (a.getType().toString().equals("org.apache.camel.spi.UriEndpoint")) {
                    return replaceLabelWithCategory(a);
                }

                return a;
            }

            private List<Expression> fallbackConverterArguments(J.Annotation fallbackConverter) {
                List<Expression> original = fallbackConverter.getArguments() == null ?
                        Collections.emptyList() : fallbackConverter.getArguments();
                List<Expression> arguments = ListUtils.map(original, arg -> {
                    if (arg instanceof J.Empty) {
                        return null;
                    }
                    if (RecipesUtil.isAnnotationArgument(arg, "canPromote")) {
                        J.Assignment canPromote = (J.Assignment) arg;
                        return canPromote.withVariable(
                                ((J.Identifier) canPromote.getVariable()).withSimpleName("fallbackCanPromote"));
                    }
                    return arg;
                });
                Space prefix = arguments.isEmpty() ? Space.EMPTY : Space.SINGLE_SPACE;
                return ListUtils.concat(arguments, RecipesUtil.createAnnotationArgument(
                        prefix, "fallback", RecipesUtil.createBooleanLiteral(true)));
            }

            private J.Annotation replaceUriWithValue(J.Annotation a) {
                if (RecipesUtil.findAnnotationArgument(a, "uri") == null) {
                    return a;
                }
                boolean onlyArgument = a.getArguments().size() == 1;
                return a.withArguments(ListUtils.map(a.getArguments(), arg -> {
                    if (!RecipesUtil.isAnnotationArgument(arg, "uri")) {
                        return arg;
                    }
                    J.Assignment uri = (J.Assignment) arg;
                    if (onlyArgument) {
                        return uri.getAssignment().withPrefix(uri.getPrefix());
                    }
                    return uri.withVariable(((J.Identifier) uri.getVariable()).withSimpleName("value"));
                }));
            }

            private J.Annotation replaceLabelWithCategory(J.Annotation a) {
                J.Assignment label = RecipesUtil.findAnnotationArgument(a, "label");
                if (label == null) {
                    return a;
                }
                String originalValue = label.getAssignment().printTrimmed(getCursor()).replaceAll("\\s", "");
                J.NewArray categories;
                try {
                    String constant = RecipesUtil.Category.valueOf(originalValue.toUpperCase().replaceAll("\"", ""))
                            .getValue();
                    maybeAddImport("org.apache.camel.Category", null, false);
                    categories = RecipesUtil.createArrayInitializer(
                            RecipesUtil.createConstantReference("org.apache.camel.Category", constant), Space.EMPTY);
                } catch (IllegalArgumentException e) {
                    // the label stays a String, which doesn't compile as a category, so the user has to pick one
                    categories = RecipesUtil.createArrayInitializer(label.getAssignment().withPrefix(Space.EMPTY),
                            Space.build("", Collections.singletonList(
                                    new TextComment(true, "unknown_value", "", Markers.EMPTY))));
                }
                J.Assignment category = RecipesUtil.createAnnotationArgument(Space.EMPTY, "category", categories);
                return a.withArguments(ListUtils.map(a.getArguments(), arg -> arg == label ? category : arg));
            }

            @Override
            protected J.MethodInvocation doVisitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                J.MethodInvocation mi = super.doVisitMethodInvocation(method, ctx);

                //if adapt method invocation is used as a select for another method invocation, it is replaced
                if (mi.getSelect() != null && adaptCache.containsKey(mi.getSelect().getId())) {
                    getCursor().putMessage("adapt_cast", mi.getSelect().getId());
                } else
                // context.getExtension(ExtendedCamelContext.class).getComponentNameResolver() -> PluginHelper.getComponentNameResolver(context)
                if (getMethodMatcher(MATCHER_CONTEXT_GET_ENDPOINT_MAP).matches(mi, false)) {
                    mi = mi.withName(new J.Identifier(
                            Tree.randomId(), mi.getPrefix(), Markers.EMPTY, Collections.emptyList(),
                            "/* " + mi.getSimpleName() + " has been removed, consider getEndpointRegistry() instead */",
                            mi.getType(), null));
                }
                // ProducerTemplate.asyncCallback() has been replaced by 'asyncSend(') or 'asyncRequest()'
                else if (getMethodMatcher(M_PRODUCER_TEMPLATE_ASYNC_CALLBACK).matches(mi, false)) {
                    mi = RecipesUtil.withMultilineComment(mi, String.format(
                            " Method '%s()' has been replaced by 'asyncSend()' or 'asyncRequest()'.", mi.getSimpleName()));
                }
                //context.adapt(ModelCamelContext.class) -> ((ModelCamelContext) context)
                else if (getMethodMatcher(M_CONTEXT_ADAPT).matches(mi, false)) {
                    if (mi.getType().isAssignableFrom(Pattern.compile("org.apache.camel.model.ModelCamelContext"))) {
                        J.Identifier type = RecipesUtil.createIdentifier(
                                mi.getPrefix(), "ModelCamelContext", "org.apache.camel.model.ModelCamelContext");
                        J.Parentheses<Expression> cast = RecipesUtil.createParenthesizedExpression(
                                (Expression) RecipesUtil.createTypeCast(type, mi.getSelect()));
                        //put the type cast into cache in case it is replaced lately
                        mi = RecipesUtil.withMultilineComment(mi, "Method 'adapt' was removed.");
                        adaptCache.put(method.getId(), cast);
                    } else if (mi.getType().isAssignableFrom(Pattern.compile("org.apache.camel.ExtendedCamelContext"))) {
                        mi = mi.withName(mi.getName().withSimpleName("getCamelContextExtension"))
                                .withArguments(Collections.emptyList());
                        maybeRemoveImport("org.apache.camel.ExtendedCamelContext");
                    }
                }
                //exchange.adapt(ExtendedExchange.class) -> exchange.getExchangeExtension()
                else if (getMethodMatcher(M_EXCHANGE_ADAPT).matches(mi, false) &&
                        mi.getType().isAssignableFrom(Pattern.compile("org.apache.camel.ExtendedExchange"))) {
                    mi = mi.withName(mi.getName().withSimpleName("getExchangeExtension"))
                            .withArguments(Collections.emptyList());
                    maybeRemoveImport("org.apache.camel.ExtendedExchange");
                }
                //newExchange.getProperty(ExchangePropertyKey.FAILURE_HANDLED) -> newExchange.getExchangeExtension().isFailureHandled()
                else if (getMethodMatcher(M_EXCHANGE_GET_PROPERTY).matches(mi, false) &&
                        mi.getArguments().get(0).toString().endsWith("FAILURE_HANDLED")) {
                    mi = RecipesUtil.replaceWithCallChain(
                            mi, "getExchangeExtension", "isFailureHandled", Collections.emptyList());
                    maybeRemoveImport("org.apache.camel.ExchangePropertyKey");
                }
                //exchange.removeProperty(ExchangePropertyKey.FAILURE_HANDLED); -> exchange.getExchangeExtension().setFailureHandled(false);
                else if (getMethodMatcher(M_EXCHANGE_REMOVE_PROPERTY).matches(mi, false) &&
                        mi.getArguments().get(0).toString().endsWith("FAILURE_HANDLED")) {
                    mi = RecipesUtil.replaceWithCallChain(mi, "getExchangeExtension", "setFailureHandled",
                            Collections.singletonList(RecipesUtil.createBooleanLiteral(false)));
                    maybeRemoveImport("org.apache.camel.ExchangePropertyKey");
                }
                //exchange.setProperty(ExchangePropertyKey.FAILURE_HANDLED, failureHandled); -> exchange.getExchangeExtension().setFailureHandled(failureHandled);
                else if (getMethodMatcher(M_EXCHANGE_SET_PROPERTY).matches(mi, false) &&
                        mi.getArguments().get(0).toString().endsWith("FAILURE_HANDLED")) {
                    mi = RecipesUtil.replaceWithCallChain(mi, "getExchangeExtension", "setFailureHandled",
                            Collections.singletonList(mi.getArguments().get(1).withPrefix(Space.EMPTY)));
                    maybeRemoveImport("org.apache.camel.ExchangePropertyKey");
                }
                //'org.apache.camel.catalogCamelCatalog.archetypeCatalogAsXml()` has been removed
                else if (getMethodMatcher(M_CATALOG_ARCHETYPE_AS_XML).matches(mi, false)) {
                    mi = RecipesUtil.withMultilineComment(mi, " Method '" + mi.getSimpleName() + "' has been removed. ");
                }
                //context().setDumpRoutes(true); -> context().setDumpRoutes("xml");(or "yaml")
                else if (getMethodMatcher(M_CONTEXT_SET_DUMP_ROUTES).matches(mi, false)) {
                    mi = RecipesUtil.withMultilineComment(mi,
                            " Method '" + mi.getSimpleName() + "' accepts String parameter ('xml' or 'yaml' or 'false'). ");
                }
                //Boolean isDumpRoutes(); -> getDumpRoutes(); with returned type String
                else if (getMethodMatcher(M_CONTEXT_IS_DUMP_ROUTES).matches(mi, false)) {
                    mi = mi.withName(mi.getName().withSimpleName("getDumpRoutes"))
                            .withComments(Collections.singletonList(RecipesUtil.createMultinlineComment(
                                    " Method 'getDumpRoutes' returns String value ('xml' or 'yaml' or 'false'). ")));
                }
                // (CamelRuntimeCatalog) context.getExtension(RuntimeCamelCatalog.class) -> context.getCamelContextExtension().getContextPlugin(RuntimeCamelCatalog.class);
                else if (getMethodMatcher(MATCHER_CONTEXT_GET_EXT).matches(mi, false) &&
                        "getExtension".equals(mi.getSimpleName())) {

                    // keeps the type of getExtension, which MoveGetterToPluginHelper looks for
                    mi = RecipesUtil.replaceWithCallChain(
                                    mi, "getCamelContextExtension", "getContextPlugin", mi.getArguments())
                            .withMethodType(mi.getMethodType());
                    //remove type cast before expression
                    if (getCursor().getParent().getValue() instanceof J.TypeCast &&
                            ((J.TypeCast) getCursor().getParent().getValue()).getType().equals(mi.getType())) {
                        getCursor().getParent().putMessage("remove_type_cast", mi);
                    }

                }
                return mi;
            }

            @Override
            public @Nullable J postVisit(J tree, ExecutionContext ctx) {
                J j = super.postVisit(tree, ctx);

                UUID adaptCast = getCursor().getMessage("adapt_cast");

                if (adaptCast != null) {
                    J.MethodInvocation mi = (J.MethodInvocation) j;
                    maybeAddImport("org.apache.camel.model.ModelCamelContext");
                    return mi.withSelect((Expression) adaptCache.get(adaptCast));
                }

                J removeTypeCast = getCursor().getMessage("remove_type_cast");

                if (removeTypeCast != null) {
                    return removeTypeCast;
                }

                return j;
            }

        });
    }

}
