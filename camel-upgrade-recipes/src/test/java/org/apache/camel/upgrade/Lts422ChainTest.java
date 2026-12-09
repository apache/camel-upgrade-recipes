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
package org.apache.camel.upgrade;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the 4.22 LTS chain ({@code 4.22LTS.yaml}): every 4.22.x patch recipe is reachable from
 * {@code Camel422LTSMigrationRecipe}, as are the older-line patch recipes the 4.22.x chains reference, and no recipe
 * of a newer minor (4.23, 4.24, ...) nor the Java 21 upgrade is, because the LTS line does not have those changes.
 * The 4.22.x patch recipes are also reachable from the latest {@code CamelMigrationRecipe}.
 */
public class Lts422ChainTest {

    private static final Path REWRITE_PATH = Paths.get("src/main/resources/META-INF/rewrite");
    private static final String PREFIX = "org.apache.camel.upgrade.";
    private static final String LTS_RECIPE = PREFIX + "Camel422LTSMigrationRecipe";
    private static final String LATEST_RECIPE = PREFIX + "CamelMigrationRecipe";
    private static final Pattern NAME = Pattern.compile("^name:\\s*(\\S+)\\s*$");
    private static final Pattern LIST_ITEM = Pattern.compile("^\\s*-\\s*(org\\.apache\\.camel\\.upgrade\\.[\\w.]+):?\\s*$");
    private static final Pattern PATCH_FILE = Pattern.compile("4\\.22\\.(\\d+)\\.yaml");

    /** Recipes referenced by the 4.21 and 4.22.x chains that live in an older patch namespace. */
    private static final List<String> INHERITED = List.of(PREFIX + "camel418_3.upgradeCxfHeaders",
            PREFIX + "camel418_6.upgradeOpenstackSwiftHeaders",
            PREFIX + "camel418_6.upgradePubNubOverrideChannel",
            PREFIX + "camel418_6.migratePqcParameterSpecs",
            PREFIX + "camel418_6.flagJaxbPartClassHeaders",
            PREFIX + "camel418_6.flagSmppCredentialHeaders",
            PREFIX + "camel418_6.flagRedisAggregationRepository",
            PREFIX + "camel418_6.flagNettyPayloadHelperWithoutEndpoint",
            PREFIX + "camel418_6.flagDynamicEndpointOptionValues",
            PREFIX + "camel418_6.flagWhatsAppWebhookWithoutSecret");
    /** A version namespace such as camel423 or camel424_1, with its minor version. */
    private static final Pattern VERSION_NAMESPACE = Pattern.compile("^" + Pattern.quote(PREFIX) + "camel4(\\d+)(?:_\\d+)?\\..*");
    private static final List<String> JAVA_21 = List.of(PREFIX + "UpgradeToJava21", PREFIX + "JavaVersion21");

    @Test
    void ltsChainHasEveryPatchRecipeAndNoNewerRecipe() throws IOException {
        Map<String, List<String>> recipeLists = recipeLists();
        List<String> patchRecipes = new ArrayList<>();
        try (Stream<Path> paths = Files.list(REWRITE_PATH)) {
            for (Path yamlFile : paths.filter(p -> p.toString().endsWith(".yaml")).sorted().toList()) {
                Matcher patch = PATCH_FILE.matcher(yamlFile.getFileName().toString());
                if (patch.matches()) {
                    patchRecipes.add(PREFIX + "camel422_" + patch.group(1) + ".CamelMigrationRecipe");
                }
            }
        }

        Set<String> reachable = reachable(recipeLists, LTS_RECIPE);
        Set<String> reachableFromLatest = reachable(recipeLists, LATEST_RECIPE);

        assertTrue(recipeLists.containsKey(LTS_RECIPE), LTS_RECIPE + " not found");
        assertTrue(!patchRecipes.isEmpty(), "no 4.22.x patch recipe found");
        for (String recipe : patchRecipes) {
            assertTrue(recipeLists.get(LTS_RECIPE).contains(recipe), recipe + " is not chained in 4.22LTS.yaml");
            assertTrue(reachableFromLatest.contains(recipe), recipe + " is not reachable from " + LATEST_RECIPE);
        }
        for (String recipe : INHERITED) {
            assertTrue(reachable.contains(recipe), recipe + " is not reachable from " + LTS_RECIPE);
        }
        assertNoNewerRecipe(recipeLists, reachable, LTS_RECIPE, 22);
    }

    @Test
    void lts418ChainHasNoNewerRecipe() throws IOException {
        String lts418 = PREFIX + "Camel418LTSMigrationRecipe";
        Map<String, List<String>> recipeLists = recipeLists();
        assertTrue(recipeLists.containsKey(lts418), lts418 + " not found");
        assertTrue(reachable(recipeLists, lts418).contains(PREFIX + "camel418_6.CamelMigrationRecipe"),
                "camel418_6 is not reachable from " + lts418);
        assertNoNewerRecipe(recipeLists, reachable(recipeLists, lts418), lts418, 18);
    }

    /**
     * No declarative recipe of a minor after {@code minor} nor the Java 21 upgrade is reachable from the LTS recipe.
     * A Java recipe class may live in a newer version package and be reused by an older patch (4.18.1 uses
     * camel419.YamlDsl419RoutePolicyRecipe), so only the recipes defined in the yaml files count.
     */
    private static void assertNoNewerRecipe(Map<String, List<String>> recipeLists, Set<String> reachable,
                                            String ltsRecipe, int minor) {
        List<String> newer = reachable.stream().filter(recipeLists::containsKey).filter(r -> {
            Matcher version = VERSION_NAMESPACE.matcher(r);
            return version.matches() && Integer.parseInt(version.group(1)) > minor;
        }).toList();
        assertTrue(newer.isEmpty(), "recipes of a newer minor reachable from " + ltsRecipe + ": " + newer);
        List<String> java21 = reachable.stream().filter(JAVA_21::contains).toList();
        assertTrue(java21.isEmpty(), "Java 21 recipes reachable from " + ltsRecipe + ": " + java21);
    }

    private static Set<String> reachable(Map<String, List<String>> recipeLists, String root) {
        Set<String> reachable = new LinkedHashSet<>();
        Deque<String> todo = new ArrayDeque<>(List.of(root));
        while (!todo.isEmpty()) {
            String recipe = todo.pop();
            if (reachable.add(recipe)) {
                todo.addAll(recipeLists.getOrDefault(recipe, List.of()));
            }
        }
        return reachable;
    }

    /** The recipe list of every declarative recipe of the module, by recipe name. */
    private static Map<String, List<String>> recipeLists() throws IOException {
        Map<String, List<String>> recipeLists = new HashMap<>();
        try (Stream<Path> paths = Files.list(REWRITE_PATH)) {
            for (Path yamlFile : paths.filter(p -> p.toString().endsWith(".yaml")).sorted().toList()) {
                String current = null;
                for (String line : Files.readAllLines(yamlFile)) {
                    Matcher name = NAME.matcher(line);
                    Matcher item = LIST_ITEM.matcher(line);
                    if (name.matches()) {
                        current = name.group(1);
                        recipeLists.putIfAbsent(current, new ArrayList<>());
                    } else if (current != null && item.matches()) {
                        recipeLists.get(current).add(item.group(1));
                    }
                }
            }
        }

        return recipeLists;
    }
}
