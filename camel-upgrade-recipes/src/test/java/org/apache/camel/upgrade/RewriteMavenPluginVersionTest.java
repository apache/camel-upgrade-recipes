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

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The {@code rewrite-maven-plugin.version} entry of {@code versions.properties} is the version of the
 * rewrite-maven-plugin that the Camel CLI ({@code camel update run}) runs the recipes of this release with.
 * It must be the version managed by the rewrite-recipe-bom the recipes are built with, so that the plugin brings
 * the OpenRewrite release the recipes are compiled and tested against.
 * <p>
 * Maven resolves that version: maven-dependency-plugin copies the rewrite-maven-plugin without a version, so with
 * the version of the dependency management of the build, to {@code camel.upgrade.test.rewriteMavenPluginJar}.
 */
class RewriteMavenPluginVersionTest {

    private static final String PLUGIN_POM_PROPERTIES
            = "META-INF/maven/org.openrewrite.maven/rewrite-maven-plugin/pom.properties";

    @Test
    void rewriteMavenPluginVersionIsManagedByTheRecipeBom() throws Exception {
        String declared = CamelTestUtil.getString("rewrite-maven-plugin.version",
                "Could not determine the rewrite-maven-plugin version from properties file.");
        assertFalse(declared.isBlank(), "rewrite-maven-plugin.version not found in versions.properties. "
                + "Ensure the project has been built (mvn process-resources).");
        assertFalse(declared.contains("@"), "rewrite-maven-plugin.version is not filtered: " + declared);

        String managed = managedPluginVersion();
        assertEquals(managed, declared,
                String.format("The rewrite-maven-plugin.version property (%s) differs from the rewrite-maven-plugin version "
                                + "managed by rewrite-recipe-bom (%s). Please update <rewrite-maven-plugin.version> in pom.xml to %s",
                        declared, managed, managed));
    }

    private static String managedPluginVersion() throws Exception {
        String file = System.getProperty("camel.upgrade.test.rewriteMavenPluginJar");
        assertNotNull(file, "camel.upgrade.test.rewriteMavenPluginJar is not set: run the test with Maven, "
                + "for example mvn test -pl camel-upgrade-recipes -Dtest=RewriteMavenPluginVersionTest, as the surefire "
                + "configuration sets it");
        Path plugin = Paths.get(file);
        assertTrue(Files.isRegularFile(plugin), "Run mvn process-test-resources first, without -DskipTests: "
                + "maven-dependency-plugin copies the rewrite-maven-plugin to " + plugin);

        try (JarFile jar = new JarFile(plugin.toFile())) {
            ZipEntry entry = jar.getEntry(PLUGIN_POM_PROPERTIES);
            assertNotNull(entry, plugin + " has no " + PLUGIN_POM_PROPERTIES);
            Properties properties = new Properties();
            try (InputStream is = jar.getInputStream(entry)) {
                properties.load(is);
            }
            String version = properties.getProperty("version");
            assertNotNull(version, PLUGIN_POM_PROPERTIES + " of " + plugin + " has no version");
            return version.trim();
        }
    }
}
