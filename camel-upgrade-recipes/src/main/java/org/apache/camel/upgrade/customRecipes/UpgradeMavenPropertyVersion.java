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
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.maven.MavenIsoVisitor;
import org.openrewrite.maven.tree.Version;
import org.openrewrite.xml.ChangeTagValueVisitor;
import org.openrewrite.xml.tree.Xml;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Raises a Maven property that holds a version to {@code newVersion}. The property is left alone when it already
 * holds that version or a newer one, or a value that is not a version. A property that refers to another one
 * ({@code ${security.line}}) is set to {@code newVersion} when the reference resolves to an older version, as
 * ChangePropertyValue does, and left alone otherwise. The reference is resolved from the pom being visited first
 * (the properties of the same profile, then those of the project), then from the resolved model.
 * <p>
 * {@code org.openrewrite.maven.ChangePropertyValue} sets the value whatever it is, and decides whether to run from
 * the resolved model of the pom rather than from the pom itself. A migration chained with an older target (the
 * Spring Boot 3 to 4 migration targets the Spring line of the 4.22 LTS) then lowers a property that is already newer,
 * and when the lowered pom cannot be resolved again, a later ChangePropertyValue to the newer target reads the stale
 * model, finds its value there and does nothing. This recipe reads the value in the pom.
 */
public class UpgradeMavenPropertyVersion extends Recipe {

    private static final Pattern VERSION = Pattern.compile("\\d+(\\.\\d+)*([.-][0-9A-Za-z.-]+)?");
    private static final Pattern REFERENCE = Pattern.compile("\\$\\{([^}]+)}");

    @Option(displayName = "Key", description = "The name of the Maven property holding the version.",
            example = "spring-boot.version")
    String key;

    @Option(displayName = "New version", description = "The version to raise the property to.",
            example = "4.2.0")
    String newVersion;

    public UpgradeMavenPropertyVersion() {
    }

    public UpgradeMavenPropertyVersion(String key, String newVersion) {
        this.key = key;
        this.newVersion = newVersion;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public void setNewVersion(String newVersion) {
        this.newVersion = newVersion;
    }

    @Override
    public String getDisplayName() {
        return "Upgrade the version held by a Maven property";
    }

    @Override
    public String getDescription() {
        return "Raises a Maven property that holds a version, and never lowers it: a property that already holds the "
               + "version, a newer one or a value that is not a version is left alone. A reference to another "
               + "property is replaced when it resolves to an older version.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return new MavenIsoVisitor<>() {
            @Override
            public Xml.Tag visitTag(Xml.Tag tag, ExecutionContext ctx) {
                if ((isPropertyTag() || isProfilePropertyTag()) && key.equals(tag.getName())) {
                    String current = tag.getValue().map(String::trim).orElse("");
                    if (current.contains("${")) {
                        String local = valueInThisPom(current);
                        current = local != null ? local : getResolutionResult().getPom().getValue(current);
                    }
                    if (current != null && VERSION.matcher(current).matches()
                        && new Version(current).compareTo(new Version(newVersion)) < 0) {
                        doAfterVisit(new ChangeTagValueVisitor<>(tag, newVersion));
                        maybeUpdateModel();
                    }
                }
                return super.visitTag(tag, ctx);
            }

            /**
             * The value of a single {@code ${name}} reference in the pom as it is now, which the resolved model may not
             * be yet: the properties block of the tag (a profile's own first), then the properties of the project.
             */
            private String valueInThisPom(String reference) {
                Matcher matcher = REFERENCE.matcher(reference);
                if (!matcher.matches()) {
                    return null;
                }
                String name = matcher.group(1);
                String value = getCursor().getParentTreeCursor().getValue() instanceof Xml.Tag properties
                        ? properties.getChildValue(name).orElse(null) : null;
                if (value == null) {
                    Xml.Document document = getCursor().firstEnclosing(Xml.Document.class);
                    value = document == null ? null : document.getRoot().getChild("properties")
                            .flatMap(properties -> properties.getChildValue(name)).orElse(null);
                }
                return value == null || value.contains("${") ? null : value.trim();
            }
        };
    }
}
