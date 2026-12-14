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

import org.junit.jupiter.api.Test;
import org.openrewrite.test.RewriteTest;

import static org.openrewrite.yaml.Assertions.yaml;

/** The cases CamelUpdate424Test does not cover: a mapping emptied at the root of a document or in a sequence. */
class DeleteYamlKeyKeepingParentTest implements RewriteTest {

    @Test
    void keepsAnEmptiedMappingAtTheRoot() {
        rewriteRun(
                spec -> spec.recipe(new DeleteYamlKeyKeepingParent("$.lengthMarker")),
                yaml("lengthMarker: true\n", "{}\n")
        );
    }

    @Test
    void keepsAnEmptiedMappingInASequence() {
        rewriteRun(
                spec -> spec.recipe(new DeleteYamlKeyKeepingParent("$.items[*].lengthMarker")),
                yaml(
                        "items:\n  - lengthMarker: true\n  - other: 1\n",
                        "items:\n  - {}\n  - other: 1\n"
                )
        );
    }
}
