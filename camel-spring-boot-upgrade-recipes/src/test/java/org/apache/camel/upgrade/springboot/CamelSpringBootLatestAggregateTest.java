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
package org.apache.camel.upgrade.springboot;

import org.apache.camel.upgrade.CamelTestUtil;
import org.junit.jupiter.api.Test;
import org.openrewrite.DocumentExample;
import org.openrewrite.Recipe;
import org.openrewrite.config.Environment;
import org.openrewrite.config.YamlResourceLoader;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Properties;

import static org.openrewrite.maven.Assertions.pomXml;

/**
 * Runs the Camel Spring Boot latest aggregate ({@code CamelSpringBootMigrationRecipe} of latest.yaml) end to end
 * (apache/camel-upgrade-recipes#147).
 * <p>
 * The Camel Spring Boot target of latest.yaml is {@code project.version}, a SNAPSHOT that cannot be resolved between
 * releases. The tests run latest.yaml with that target replaced by the latest Camel release
 * ({@code camel-latest-version}), which is what the released jar does; when {@code project.version} is the release,
 * nothing is replaced. The Spring targets are read from the pom ({@code spring-versions.properties}), so the
 * expectations follow a Spring Boot bump.
 * <p>
 * The nested Spring Boot 3 to 4 migration targets the Spring line of the 4.22 LTS, and the aggregate moves on to the
 * latest line afterwards: the tests start from versions other than those targets, so that the nested migration does
 * change them, and check that a second run, or a project already on the latest line, is left alone.
 */
class CamelSpringBootLatestAggregateTest implements RewriteTest {

    private static final String RECIPE = "org.apache.camel.upgrade.CamelSpringBootMigrationRecipe";
    private static final String RELEASED_RECIPE = RECIPE + "AtLatestRelease";

    private static final String CAMEL_VERSION = CamelTestUtil.getCamelLatestVersion();
    private static final Properties SPRING = springVersions();
    private static final String SPRING_BOOT = SPRING.getProperty("spring-boot-version");
    private static final String SPRING_FRAMEWORK = SPRING.getProperty("springframework-version");
    private static final String SPRING_SECURITY = SPRING.getProperty("spring-security-version");
    private static final String SPRING_BATCH = SPRING.getProperty("spring-batch-version");

    private static Recipe releasedRecipe;

    @Override
    public void defaults(RecipeSpec spec) {
        spec.recipe(releasedRecipe());
    }

    private static synchronized Recipe releasedRecipe() {
        if (releasedRecipe == null) {
            String yaml = latestYaml()
                    .replace("name: " + RECIPE + "\n", "name: " + RELEASED_RECIPE + "\n")
                    .replaceAll("\\d+\\.\\d+\\.\\d+-SNAPSHOT", CAMEL_VERSION);
            releasedRecipe = Environment.builder()
                    .scanRuntimeClasspath()
                    .load(new YamlResourceLoader(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)),
                            URI.create("latest-released.yaml"), new Properties()))
                    .build()
                    .activateRecipes(RELEASED_RECIPE);
        }
        return releasedRecipe;
    }

    /** latest.yaml of this module (camel-upgrade-recipes has one too), as filtered by the build. */
    private static String latestYaml() {
        try {
            for (URL url : Collections.list(CamelSpringBootLatestAggregateTest.class.getClassLoader()
                    .getResources("META-INF/rewrite/latest.yaml"))) {
                try (InputStream is = url.openStream()) {
                    // a checkout with CRLF line endings keeps them in the filtered resource
                    String yaml = new String(is.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
                    if (yaml.contains("name: " + RECIPE + "\n")) {
                        return yaml;
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        throw new IllegalStateException("latest.yaml defining " + RECIPE + " not found on the test classpath");
    }

    private static Properties springVersions() {
        Properties properties = new Properties();
        try (InputStream is = CamelSpringBootLatestAggregateTest.class.getClassLoader()
                .getResourceAsStream("spring-versions.properties")) {
            properties.load(is);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return properties;
    }

    @DocumentExample
    @Test
    void springBoot41ParentProject() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <modelVersion>4.0.0</modelVersion>
                            <parent>
                                <groupId>org.springframework.boot</groupId>
                                <artifactId>spring-boot-starter-parent</artifactId>
                                <version>4.1.0</version>
                            </parent>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <camel-spring-boot-version>4.22.0</camel-spring-boot-version>
                                <spring-security.version>7.1.0</spring-security.version>
                                <spring-batch.version>6.0.0</spring-batch.version>
                                <maven.compiler.release>17</maven.compiler.release>
                            </properties>
                            <dependencyManagement>
                                <dependencies>
                                    <dependency>
                                        <groupId>org.apache.camel.springboot</groupId>
                                        <artifactId>camel-spring-boot-bom</artifactId>
                                        <version>${camel-spring-boot-version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                </dependencies>
                            </dependencyManagement>
                            <dependencies>
                                <dependency>
                                    <groupId>org.apache.camel.springboot</groupId>
                                    <artifactId>camel-spring-rabbitmq-starter</artifactId>
                                </dependency>
                                <dependency>
                                    <groupId>org.springframework.boot</groupId>
                                    <artifactId>spring-boot-starter-amqp</artifactId>
                                </dependency>
                            </dependencies>
                        </project>
                        """,
                        """
                        <project>
                            <modelVersion>4.0.0</modelVersion>
                            <parent>
                                <groupId>org.springframework.boot</groupId>
                                <artifactId>spring-boot-starter-parent</artifactId>
                                <version>%s</version>
                            </parent>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <camel-spring-boot-version>%s</camel-spring-boot-version>
                                <java.version>21</java.version>
                                <spring-security.version>%s</spring-security.version>
                                <spring-batch.version>%s</spring-batch.version>
                                <maven.compiler.release>21</maven.compiler.release>
                            </properties>
                            <dependencyManagement>
                                <dependencies>
                                    <dependency>
                                        <groupId>org.apache.camel.springboot</groupId>
                                        <artifactId>camel-spring-boot-bom</artifactId>
                                        <version>${camel-spring-boot-version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                </dependencies>
                            </dependencyManagement>
                            <dependencies>
                                <dependency>
                                    <groupId>org.apache.camel.springboot</groupId>
                                    <artifactId>camel-spring-rabbitmq-starter</artifactId>
                                </dependency>
                                <dependency>
                                    <groupId>org.springframework.boot</groupId>
                                    <artifactId>spring-boot-starter-rabbitmq</artifactId>
                                </dependency>
                            </dependencies>
                        </project>
                        """.formatted(SPRING_BOOT, CAMEL_VERSION, SPRING_SECURITY, SPRING_BATCH)
                )
        );
    }

    /**
     * A Spring Boot 3 project with property-managed BOMs: the nested Spring Boot 3 to 4 migration moves it to the
     * 4.22 LTS line first, and the aggregate then to the latest one, without leaving any property on the 4.22 LTS line.
     * A property that refers to an older version is replaced, and the newer version of an inactive profile stays.
     */
    @Test
    void springBoot3ProjectWithPropertyManagedBoms() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <modelVersion>4.0.0</modelVersion>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <spring-boot.version>3.5.16</spring-boot.version>
                                <spring.version>6.2.19</spring.version>
                                <security.line>6.5.11</security.line>
                                <spring-security.version>${security.line}</spring-security.version>
                                <camel-spring-boot-version>4.18.6</camel-spring-boot-version>
                                <maven.compiler.release>17</maven.compiler.release>
                            </properties>
                            <profiles>
                                <profile>
                                    <id>next-spring-boot</id>
                                    <properties>
                                        <spring-boot.version>99.0.0</spring-boot.version>
                                    </properties>
                                </profile>
                            </profiles>
                            <dependencyManagement>
                                <dependencies>
                                    <dependency>
                                        <groupId>org.springframework.boot</groupId>
                                        <artifactId>spring-boot-dependencies</artifactId>
                                        <version>${spring-boot.version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                    <dependency>
                                        <groupId>org.apache.camel.springboot</groupId>
                                        <artifactId>camel-spring-boot-bom</artifactId>
                                        <version>${camel-spring-boot-version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                </dependencies>
                            </dependencyManagement>
                            <dependencies>
                                <dependency>
                                    <groupId>org.apache.camel.springboot</groupId>
                                    <artifactId>camel-spring-rabbitmq-starter</artifactId>
                                </dependency>
                                <dependency>
                                    <groupId>org.springframework.boot</groupId>
                                    <artifactId>spring-boot-starter-amqp</artifactId>
                                </dependency>
                            </dependencies>
                        </project>
                        """,
                        """
                        <project>
                            <modelVersion>4.0.0</modelVersion>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <spring-boot.version>%s</spring-boot.version>
                                <spring.version>%s</spring.version>
                                <security.line>6.5.11</security.line>
                                <spring-security.version>%s</spring-security.version>
                                <camel-spring-boot-version>%s</camel-spring-boot-version>
                                <maven.compiler.release>21</maven.compiler.release>
                            </properties>
                            <profiles>
                                <profile>
                                    <id>next-spring-boot</id>
                                    <properties>
                                        <spring-boot.version>99.0.0</spring-boot.version>
                                    </properties>
                                </profile>
                            </profiles>
                            <dependencyManagement>
                                <dependencies>
                                    <dependency>
                                        <groupId>org.springframework.boot</groupId>
                                        <artifactId>spring-boot-dependencies</artifactId>
                                        <version>${spring-boot.version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                    <dependency>
                                        <groupId>org.apache.camel.springboot</groupId>
                                        <artifactId>camel-spring-boot-bom</artifactId>
                                        <version>${camel-spring-boot-version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                </dependencies>
                            </dependencyManagement>
                            <dependencies>
                                <dependency>
                                    <groupId>org.apache.camel.springboot</groupId>
                                    <artifactId>camel-spring-rabbitmq-starter</artifactId>
                                </dependency>
                                <dependency>
                                    <groupId>org.springframework.boot</groupId>
                                    <artifactId>spring-boot-starter-rabbitmq</artifactId>
                                </dependency>
                            </dependencies>
                        </project>
                        """.formatted(SPRING_BOOT, SPRING_FRAMEWORK, SPRING_SECURITY, CAMEL_VERSION)
                )
        );
    }

    /**
     * A project the aggregate already migrated is left alone. The nested Spring Boot 3 to 4 migration used to lower
     * spring-boot.version to the 4.22 LTS line, where spring-boot-starter-rabbitmq has no managed version; the model
     * could not be resolved again, and the later step of the aggregate read the stale model and did not raise it back.
     */
    @Test
    void secondRunChangesNothing() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <modelVersion>4.0.0</modelVersion>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <spring-boot.version>%s</spring-boot.version>
                                <spring-security.version>%s</spring-security.version>
                                <spring-batch.version>%s</spring-batch.version>
                                <camel-spring-boot-version>%s</camel-spring-boot-version>
                                <maven.compiler.release>21</maven.compiler.release>
                            </properties>
                            <dependencyManagement>
                                <dependencies>
                                    <dependency>
                                        <groupId>org.springframework.boot</groupId>
                                        <artifactId>spring-boot-dependencies</artifactId>
                                        <version>${spring-boot.version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                    <dependency>
                                        <groupId>org.apache.camel.springboot</groupId>
                                        <artifactId>camel-spring-boot-bom</artifactId>
                                        <version>${camel-spring-boot-version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                </dependencies>
                            </dependencyManagement>
                            <dependencies>
                                <dependency>
                                    <groupId>org.apache.camel.springboot</groupId>
                                    <artifactId>camel-spring-rabbitmq-starter</artifactId>
                                </dependency>
                                <dependency>
                                    <groupId>org.springframework.boot</groupId>
                                    <artifactId>spring-boot-starter-rabbitmq</artifactId>
                                </dependency>
                            </dependencies>
                        </project>
                        """.formatted(SPRING_BOOT, SPRING_SECURITY, SPRING_BATCH, CAMEL_VERSION)
                )
        );
    }

    /** A project already on the latest Spring Boot line, upgrading Camel only, keeps its Spring versions. */
    @Test
    void projectOnTheLatestSpringBootLineOnlyUpgradesCamel() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <modelVersion>4.0.0</modelVersion>
                            <parent>
                                <groupId>org.springframework.boot</groupId>
                                <artifactId>spring-boot-starter-parent</artifactId>
                                <version>%1$s</version>
                            </parent>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <java.version>21</java.version>
                                <camel-spring-boot-version>4.23.0</camel-spring-boot-version>
                                <spring-security.version>%2$s</spring-security.version>
                            </properties>
                            <dependencyManagement>
                                <dependencies>
                                    <dependency>
                                        <groupId>org.apache.camel.springboot</groupId>
                                        <artifactId>camel-spring-boot-bom</artifactId>
                                        <version>${camel-spring-boot-version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                </dependencies>
                            </dependencyManagement>
                            <dependencies>
                                <dependency>
                                    <groupId>org.apache.camel.springboot</groupId>
                                    <artifactId>camel-spring-boot-starter</artifactId>
                                </dependency>
                            </dependencies>
                        </project>
                        """.formatted(SPRING_BOOT, SPRING_SECURITY),
                        """
                        <project>
                            <modelVersion>4.0.0</modelVersion>
                            <parent>
                                <groupId>org.springframework.boot</groupId>
                                <artifactId>spring-boot-starter-parent</artifactId>
                                <version>%1$s</version>
                            </parent>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <java.version>21</java.version>
                                <camel-spring-boot-version>%3$s</camel-spring-boot-version>
                                <spring-security.version>%2$s</spring-security.version>
                            </properties>
                            <dependencyManagement>
                                <dependencies>
                                    <dependency>
                                        <groupId>org.apache.camel.springboot</groupId>
                                        <artifactId>camel-spring-boot-bom</artifactId>
                                        <version>${camel-spring-boot-version}</version>
                                        <type>pom</type>
                                        <scope>import</scope>
                                    </dependency>
                                </dependencies>
                            </dependencyManagement>
                            <dependencies>
                                <dependency>
                                    <groupId>org.apache.camel.springboot</groupId>
                                    <artifactId>camel-spring-boot-starter</artifactId>
                                </dependency>
                            </dependencies>
                        </project>
                        """.formatted(SPRING_BOOT, SPRING_SECURITY, CAMEL_VERSION)
                )
        );
    }
}
