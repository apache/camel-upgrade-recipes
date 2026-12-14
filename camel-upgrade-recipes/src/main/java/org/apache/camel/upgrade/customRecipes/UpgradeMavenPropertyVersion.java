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
import org.openrewrite.Validated;
import org.openrewrite.maven.MavenIsoVisitor;
import org.openrewrite.maven.tree.Version;
import org.openrewrite.xml.ChangeTagValueVisitor;
import org.openrewrite.xml.tree.Xml;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Raises a Maven property that holds a version to {@code newVersion}. The property is left alone when it already
 * holds that version or a newer one, or a value that is not a version. A property that refers to another one
 * ({@code ${security.line}}) is set to {@code newVersion} when the reference resolves to an older version, as
 * ChangePropertyValue does, and left alone otherwise. The reference is resolved both in the pom as it is now (the
 * properties of the same profile, then those of the project), which an earlier recipe of the run may have changed
 * without updating the resolved model, and in the resolved model, which has the active profiles and the user
 * properties: the property is replaced only when neither gives the new version or a newer one.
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

    /** A target that is not a version, such as a placeholder left unfiltered at build time, fails the validation. */
    @Override
    public Validated<Object> validate() {
        return super.validate().and(Validated.test("newVersion", "must be a version, for example 4.2.0", newVersion,
                v -> v == null || VERSION.matcher(v).matches()));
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
                    boolean older;
                    if (current.contains("${")) {
                        String pomValue = valueInThisPom(current);
                        Boolean inPom = isOlder(pomValue);
                        Boolean inModel = isOlder(getResolutionResult().getPom().getValue(current));
                        // neither gives the new version or a newer one, and one of them gives an older version; a value
                        // in the pom that is not a version (a range) is kept
                        older = (pomValue == null || inPom != null) && inPom != Boolean.FALSE && inModel != Boolean.FALSE
                                && (inPom != null || inModel != null);
                    } else {
                        older = isOlder(current) == Boolean.TRUE;
                    }
                    if (older) {
                        doAfterVisit(new ChangeTagValueVisitor<>(tag, newVersion));
                        maybeUpdateModel();
                    }
                }
                return super.visitTag(tag, ctx);
            }

            /** Whether a value is a version older than the new one, or null when it is not a version. */
            private Boolean isOlder(String value) {
                if (value == null || !VERSION.matcher(value.trim()).matches()) {
                    return null;
                }
                return new Version(value.trim()).compareTo(new Version(newVersion)) < 0;
            }

            /**
             * The value of a single {@code ${name}} reference in the pom as it is now, which the resolved model may not
             * be yet: the last declaration in the properties block of the tag (a profile's own first), then in the
             * properties of the project. Null when it is not there, or not a plain value (a comment in it, another
             * reference).
             */
            private String valueInThisPom(String reference) {
                Matcher matcher = REFERENCE.matcher(reference);
                if (!matcher.matches()) {
                    return null;
                }
                String name = matcher.group(1);
                Optional<Xml.Tag> declaration = getCursor().getParentTreeCursor().getValue() instanceof Xml.Tag properties
                        ? last(properties, name) : Optional.empty();
                if (declaration.isEmpty()) {
                    Xml.Document document = getCursor().firstEnclosing(Xml.Document.class);
                    declaration = document == null ? Optional.empty()
                            : document.getRoot().getChild("properties").flatMap(properties -> last(properties, name));
                }
                String value = declaration.flatMap(Xml.Tag::getValue).orElse(null);
                return value == null || value.contains("${") ? null : value.trim();
            }

            private Optional<Xml.Tag> last(Xml.Tag properties, String name) {
                List<Xml.Tag> declarations = properties.getChildren(name);
                return declarations.isEmpty() ? Optional.empty() : Optional.of(declarations.get(declarations.size() - 1));
            }
        };
    }
}
