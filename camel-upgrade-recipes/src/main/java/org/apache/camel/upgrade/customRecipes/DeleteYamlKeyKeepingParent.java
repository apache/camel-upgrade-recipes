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

import org.openrewrite.Cursor;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.Recipe;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.yaml.JsonPathMatcher;
import org.openrewrite.yaml.YamlIsoVisitor;
import org.openrewrite.yaml.tree.Yaml;

import java.util.ArrayList;
import java.util.List;

/**
 * Deletes a YAML mapping entry like {@code org.openrewrite.yaml.DeleteKey}, but keeps the mapping it was in when it
 * was the only entry there: the mapping becomes {@code {}}.
 * <p>
 * DeleteKey removes the parents that the deletion leaves empty, so deleting the only option of a data format in the
 * Camel YAML DSL ({@code marshal: toon: lengthMarker: true}) would delete the whole marshal step. Here the step stays,
 * as {@code marshal: toon: {}}, the data format with its default options.
 */
public class DeleteYamlKeyKeepingParent extends Recipe {

    @Option(displayName = "Key path", description = "A JsonPath expression to locate the YAML entry to delete.",
            example = "$..marshal.toon.lengthMarker")
    String keyPath;

    public DeleteYamlKeyKeepingParent() {
    }

    public DeleteYamlKeyKeepingParent(String keyPath) {
        this.keyPath = keyPath;
    }

    public void setKeyPath(String keyPath) {
        this.keyPath = keyPath;
    }

    @Override
    public String getDisplayName() {
        return "Delete a YAML key and keep its parent";
    }

    @Override
    public String getDescription() {
        return "Deletes a YAML mapping entry. When it was the only entry of its mapping, the mapping is kept as an "
               + "empty flow mapping instead of being removed with its parents.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        JsonPathMatcher matcher = new JsonPathMatcher(keyPath);
        return new YamlIsoVisitor<>() {
            @Override
            public Yaml.Mapping visitMapping(Yaml.Mapping mapping, ExecutionContext ctx) {
                Yaml.Mapping m = super.visitMapping(mapping, ctx);
                List<Yaml.Mapping.Entry> entries = m.getEntries();
                List<Yaml.Mapping.Entry> kept = new ArrayList<>(entries.size());
                for (Yaml.Mapping.Entry entry : entries) {
                    if (!matcher.matches(new Cursor(getCursor(), entry))) {
                        kept.add(entry);
                    }
                }
                if (kept.size() == entries.size()) {
                    return m;
                }
                if (kept.isEmpty()) {
                    // a flow mapping keeps its braces, without the trailing comma OpenRewrite keeps in the prefix of
                    // the closing brace ({ lengthMarker: true, }) but with a comment there; a block mapping becomes
                    // " {}" after the key of its parent
                    if (m.getOpeningBracePrefix() != null) {
                        String closing = withoutComma(m.getClosingBracePrefix());
                        return m.withEntries(kept).withClosingBracePrefix(closing.isBlank() ? "" : closing);
                    }
                    // at the root of a document the mapping starts the line
                    String opening = getCursor().getParentTreeCursor().getValue() instanceof Yaml.Document ? "" : " ";
                    return new Yaml.Mapping(Tree.randomId(), m.getMarkers(), opening, kept, "", m.getAnchor(), m.getTag());
                }
                // the first entry of a flow mapping, or of the mapping of a sequence entry ("- key: value"), has a
                // prefix of its own: give it to the entry that is first now
                boolean firstHasOwnPrefix = m.getOpeningBracePrefix() != null
                                            || getCursor().getParentOrThrow().getValue() instanceof Yaml.Sequence.Entry;
                if (firstHasOwnPrefix && kept.get(0) != entries.get(0)) {
                    kept.set(0, kept.get(0).withPrefix(entries.get(0).getPrefix()));
                }
                return m.withEntries(kept);
            }
        };
    }

    /**
     * The prefix of a closing brace without its first comma that is not in a comment, and without the spaces after
     * the comma when nothing else follows it.
     */
    static String withoutComma(String prefix) {
        if (prefix == null) {
            return "";
        }
        boolean comment = false;
        for (int i = 0; i < prefix.length(); i++) {
            char c = prefix.charAt(i);
            if (c == '#') {
                comment = true;
            } else if (c == '\n') {
                comment = false;
            } else if (c == ',' && !comment) {
                String rest = prefix.substring(i + 1);
                return prefix.substring(0, i) + (rest.isBlank() && rest.indexOf('\n') < 0 ? "" : rest);
            }
        }
        return prefix;
    }
}
