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
package org.apache.camel.upgrade.camel418_3;

import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.Recipe;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Renames Camel headers like {@link RenameHeaders}, in the same places, but only in a source file that mentions the
 * component ({@code requiredText}) and does not look migrated already: it mentions neither one of the new header
 * names nor one of the {@code migratedText}, such as the constant or the Endpoint DSL method that holds a new name.
 * <p>
 * Use it when the old header names are generic and stay valid as application headers after the rename, so that code
 * written for the new names may still read an old one on purpose: for example a route that maps an incoming
 * {@code operationName} header to {@code CamelCxfOperationName} (or {@code CxfConstants.OPERATION_NAME}). Renaming
 * that file again would turn the mapping into a copy of the header onto itself. The LTS aggregates run every patch
 * recipe of their line, including the ones the project was already migrated by, so this matters on each upgrade, not
 * only on the first one.
 * <p>
 * The checks are made once per file, on the file as it was before any of the renames, so a file is migrated
 * completely or not at all.
 */
public class RenameHeadersInUnmigratedFiles extends Recipe {

    @Option(displayName = "Header mappings",
            description = "Map of old header names to new header names",
            example = "operationName: CamelCxfOperationName")
    Map<String, String> headerMappings;

    @Option(displayName = "Required text",
            description = "Only a source file containing one of these texts is renamed, for example the scheme of the "
                          + "component, so that a header of the same name in unrelated routes of the module is left alone.",
            example = "[\"cxf:\", \"cxfrs:\"]",
            required = false)
    List<String> requiredText;

    @Option(displayName = "Migrated text",
            description = "Besides the new header names, texts that show a source file is migrated already, such as "
                          + "the constant or the Endpoint DSL method holding a new header name.",
            example = "[CxfConstants.OPERATION_NAME, cxfOperationName(]",
            required = false)
    List<String> migratedText;

    public RenameHeadersInUnmigratedFiles() {
    }

    public RenameHeadersInUnmigratedFiles(Map<String, String> headerMappings) {
        this.headerMappings = headerMappings;
    }

    public void setHeaderMappings(Map<String, String> headerMappings) {
        this.headerMappings = headerMappings;
    }

    public void setRequiredText(List<String> requiredText) {
        this.requiredText = requiredText;
    }

    public void setMigratedText(List<String> migratedText) {
        this.migratedText = migratedText;
    }

    @Override
    public String getDisplayName() {
        return "Rename Camel header(s) across all DSLs in files not migrated yet";
    }

    @Override
    public String getDescription() {
        return "Renames Camel header(s) like RenameHeaders (Java header methods, Simple expressions, XML and YAML DSL), " +
               "but only in a source file that contains one of the required texts and skips a source file that already " +
               "mentions one of the new header names or of the migrated texts, where the old name may be read on purpose.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        List<TreeVisitor<?, ExecutionContext>> renames = new ArrayList<>();
        for (Map.Entry<String, String> mapping : headerMappings.entrySet()) {
            renames.add(new RenameHeaderInJavaMethod(mapping.getKey(), mapping.getValue()).getVisitor());
            renames.add(new RenameHeaderInSimpleExpression(mapping.getKey(), mapping.getValue()).getVisitor());
            renames.add(new RenameHeaderInXmlDsl(mapping.getKey(), mapping.getValue()).getVisitor());
            renames.add(new RenameHeaderInYamlDsl(mapping.getKey(), mapping.getValue()).getVisitor());
        }
        List<String> migrated = new ArrayList<>(headerMappings.values());
        if (migratedText != null) {
            migrated.addAll(migratedText);
        }
        return new UnmigratedFileVisitor(requiredText == null ? List.of() : List.copyOf(requiredText), migrated, renames);
    }

    private static class UnmigratedFileVisitor extends TreeVisitor<Tree, ExecutionContext> {
        private final List<String> requiredText;
        private final List<String> migratedText;
        private final List<TreeVisitor<?, ExecutionContext>> renames;

        UnmigratedFileVisitor(List<String> requiredText, List<String> migratedText,
                              List<TreeVisitor<?, ExecutionContext>> renames) {
            this.requiredText = requiredText;
            this.migratedText = migratedText;
            this.renames = renames;
        }

        @Override
        public boolean isAcceptable(SourceFile sourceFile, ExecutionContext ctx) {
            for (TreeVisitor<?, ExecutionContext> rename : renames) {
                if (rename.isAcceptable(sourceFile, ctx)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
            if (!(tree instanceof SourceFile)) {
                return tree;
            }
            String source = ((SourceFile) tree).printAll();
            if (!requiredText.isEmpty() && requiredText.stream().noneMatch(source::contains)) {
                return tree;
            }
            if (migratedText.stream().anyMatch(source::contains)) {
                return tree;
            }
            Tree t = tree;
            for (TreeVisitor<?, ExecutionContext> rename : renames) {
                if (t instanceof SourceFile && rename.isAcceptable((SourceFile) t, ctx)) {
                    t = rename.visit(t, ctx);
                }
            }
            return t;
        }
    }
}
