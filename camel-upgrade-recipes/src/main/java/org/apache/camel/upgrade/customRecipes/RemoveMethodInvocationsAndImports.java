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
package org.apache.camel.upgrade.customRecipes;

import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.RemoveMethodInvocationsVisitor;
import org.openrewrite.java.search.UsesMethod;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.TypeUtils;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public class RemoveMethodInvocationsAndImports extends Recipe {

    @Option(displayName = "Method pattern", description = "A method pattern that is used to find matching method invocations.",
            example = "org.apache.camel.semantic.SemanticAudit decision(..)")
    String methodPattern;

    public RemoveMethodInvocationsAndImports() {
    }

    public RemoveMethodInvocationsAndImports(String methodPattern) {
        this.methodPattern = methodPattern;
    }

    public void setMethodPattern(String methodPattern) {
        this.methodPattern = methodPattern;
    }

    @Override
    public String getDisplayName() {
        return "Remove method invocations and the imports they leave unused";
    }

    @Override
    public String getDescription() {
        return "Removes method invocations that match a method pattern, and the imports of the types that only the "
               + "removed invocations used, such as the types of their arguments.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        MethodMatcher matcher = new MethodMatcher(methodPattern);
        return Preconditions.check(new UsesMethod<>(matcher),
                new RemoveMethodInvocationsVisitor(Collections.singletonList(methodPattern)) {
                    @Override
                    public J visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                        if (matcher.matches(method)) {
                            for (String type : typesReferencedBy(method)) {
                                maybeRemoveImport(type);
                            }
                        }
                        return super.visitMethodInvocation(method, ctx);
                    }
                });
    }

    private static Set<String> typesReferencedBy(J.MethodInvocation invocation) {
        return new JavaIsoVisitor<Set<String>>() {
            @Override
            public J.Identifier visitIdentifier(J.Identifier identifier, Set<String> types) {
                JavaType.FullyQualified type = TypeUtils.asFullyQualified(identifier.getType());
                if (identifier.getFieldType() == null && type != null) {
                    types.add(type.getFullyQualifiedName());
                }
                return identifier;
            }
        }.reduce(invocation, new LinkedHashSet<>());
    }
}
