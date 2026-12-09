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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import org.apache.camel.upgrade.AbstractCamelYamlVisitor;
import org.apache.camel.upgrade.RecipesUtil;
import org.openrewrite.Cursor;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Validated;
import org.openrewrite.internal.ListUtils;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.Space;
import org.openrewrite.java.tree.TextComment;
import org.openrewrite.marker.Markers;
import org.openrewrite.xml.tree.Content;
import org.openrewrite.xml.tree.Xml;
import org.openrewrite.yaml.tree.Yaml;

/**
 * Adds a review comment in front of code a migration cannot rewrite safely, once: where a comment there contains the
 * JIRA key the comment text starts with, immediately followed by a colon ({@code CAMEL-27160:}), it is not added
 * again, even if that comment was edited, so the recipes can run on every upgrade.
 */
final class ReviewComment {

    private ReviewComment() {
    }

    /** The JIRA key a comment text starts with, for example {@code CAMEL-27052}. */
    static String key(String text) {
        String trimmed = text.trim();
        int colon = trimmed.indexOf(':');
        return colon > 0 ? trimmed.substring(0, colon) : trimmed;
    }

    /** Checks that a comment text starts with its JIRA key and a colon, which {@link #key} relies on. */
    static Validated<String> validateComment(String comment) {
        return Validated.test("comment", "must start with the JIRA key and a colon, for example ' CAMEL-12345: ...'",
                comment, c -> c == null || c.trim().matches("(?s)[A-Z][A-Z0-9]*-\\d+:.*"));
    }

    /** The name of an XML tag without its namespace prefix ({@code toD} for {@code <c:toD>}). */
    static String localName(Xml.Tag tag) {
        String name = tag.getName();
        return name.substring(name.indexOf(':') + 1);
    }

    /** Whether the compilation unit of the cursor imports the class, by name or with its package. */
    static boolean imports(Cursor cursor, String fullyQualifiedName) {
        J.CompilationUnit cu = cursor.firstEnclosing(J.CompilationUnit.class);
        if (cu == null) {
            return false;
        }
        String packageName = fullyQualifiedName.substring(0, fullyQualifiedName.lastIndexOf('.'));
        return cu.getImports().stream().anyMatch(imp -> !imp.isStatic()
                && (fullyQualifiedName.equals(imp.getTypeName())
                    || "*".equals(imp.getQualid().getSimpleName()) && packageName.equals(imp.getPackageName())));
    }

    /** Whether the compilation unit of the cursor imports the static member of the class, by name or with {@code *}. */
    static boolean importsStatic(Cursor cursor, String fullyQualifiedName, String member) {
        J.CompilationUnit cu = cursor.firstEnclosing(J.CompilationUnit.class);
        if (cu == null) {
            return false;
        }
        return cu.getImports().stream().anyMatch(imp -> imp.isStatic()
                && fullyQualifiedName.equals(imp.getTypeName())
                && (member.equals(imp.getQualid().getSimpleName()) || "*".equals(imp.getQualid().getSimpleName())));
    }

    /** Adds {@code /* text * /} in front of a Java element, after the comments it already has. */
    static <T extends J> T java(T element, String text) {
        Space prefix = element.getPrefix();
        String key = key(text) + ":";
        boolean present = prefix.getComments().stream()
                .anyMatch(c -> c instanceof TextComment && ((TextComment) c).getText().contains(key));
        if (present) {
            return element;
        }
        return element.withPrefix(prefix.withComments(
                ListUtils.concat(prefix.getComments(), new TextComment(true, text, "", Markers.EMPTY))));
    }

    /**
     * Adds an {@code <!-- text -->} sibling in front of each child tag of {@code parent} that {@code flag} accepts,
     * unless one of the comments right in front of it carries the key. The comment is a node of its own, not text in
     * the prefix of the tag, so that it is still recognised once the file has been parsed again.
     */
    static Xml.Tag xmlChildren(Xml.Tag parent, Predicate<Xml.Tag> flag, String text) {
        List<? extends Content> content = parent.getContent();
        if (content == null || content.isEmpty()) {
            return parent;
        }
        String key = key(text) + ":";
        List<Content> newContent = null;
        for (int i = 0; i < content.size(); i++) {
            Content c = content.get(i);
            if (c instanceof Xml.Tag && flag.test((Xml.Tag) c) && !precededByComment(content, i, key)) {
                if (newContent == null) {
                    newContent = new ArrayList<>(content.subList(0, i));
                }
                newContent.add(RecipesUtil.createXmlComment(text).withPrefix(c.getPrefix()));
            }
            if (newContent != null) {
                newContent.add(c);
            }
        }
        return newContent != null ? parent.withContent(newContent) : parent;
    }

    private static boolean precededByComment(List<? extends Content> content, int index, String key) {
        for (int i = index - 1; i >= 0 && content.get(i) instanceof Xml.Comment; i--) {
            if (((Xml.Comment) content.get(i)).getText().contains(key)) {
                return true;
            }
        }
        return false;
    }

    /** Returns the prefix of a YAML node with a {@code # text} line added, unless it already has one. */
    static String yamlPrefix(String prefix, String text) {
        if (prefix.contains(key(text) + ":") || prefix.indexOf('\n') < 0) {
            return prefix;
        }
        String indent = prefix.substring(prefix.lastIndexOf('\n') + 1);
        return prefix + "#" + text + "\n" + indent;
    }

    /**
     * A Camel YAML DSL visitor that flags mapping entries. The comment goes on its own line in front of the entry; an
     * entry that does not start a line, such as the first entry after the dash of a sequence item
     * ({@code - toD: ...}) or an entry of a flow mapping ({@code {name: x}}), has no indentation of its own, so the
     * comment goes in front of the sequence item that holds it instead.
     */
    abstract static class YamlVisitor extends AbstractCamelYamlVisitor {
        private final String text;
        private final Set<UUID> flaggedItems = new HashSet<>();

        YamlVisitor(String text) {
            this.text = text;
        }

        @Override
        protected void clearLocalCache() {
            flaggedItems.clear();
        }

        protected Yaml.Mapping.Entry flag(Yaml.Mapping.Entry entry) {
            if (entry.getPrefix().indexOf('\n') >= 0) {
                return entry.withPrefix(yamlPrefix(entry.getPrefix(), text));
            }
            Yaml.Sequence.Entry item = getCursor().firstEnclosing(Yaml.Sequence.Entry.class);
            if (item != null) {
                flaggedItems.add(item.getId());
            }
            return entry;
        }

        @Override
        public Yaml.Sequence doVisitSequence(Yaml.Sequence sequence, ExecutionContext ctx) {
            Yaml.Sequence s = super.doVisitSequence(sequence, ctx);
            if (flaggedItems.isEmpty()) {
                return s;
            }
            return s.withEntries(ListUtils.map(s.getEntries(),
                    item -> flaggedItems.remove(item.getId()) ? item.withPrefix(yamlPrefix(item.getPrefix(), text)) : item));
        }
    }
}
