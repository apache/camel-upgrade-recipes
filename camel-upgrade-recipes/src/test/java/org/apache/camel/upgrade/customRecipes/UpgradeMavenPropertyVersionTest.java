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
import org.openrewrite.DocumentExample;
import org.openrewrite.maven.MavenParser;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;
import org.openrewrite.xml.ChangeTagValue;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openrewrite.maven.Assertions.pomXml;

class UpgradeMavenPropertyVersionTest implements RewriteTest {

    @Override
    public void defaults(RecipeSpec spec) {
        spec.recipe(new UpgradeMavenPropertyVersion("spring-security.version", "7.2.0"));
    }

    @DocumentExample
    @Test
    void raisesAnOlderVersion() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <spring-security.version>7.1.3</spring-security.version>
                            </properties>
                            <profiles>
                                <profile>
                                    <id>milestone</id>
                                    <properties>
                                        <spring-security.version>7.2.0-M1</spring-security.version>
                                    </properties>
                                </profile>
                            </profiles>
                        </project>
                        """,
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <spring-security.version>7.2.0</spring-security.version>
                            </properties>
                            <profiles>
                                <profile>
                                    <id>milestone</id>
                                    <properties>
                                        <spring-security.version>7.2.0</spring-security.version>
                                    </properties>
                                </profile>
                            </profiles>
                        </project>
                        """
                )
        );
    }

    /** Unlike ChangePropertyValue, a newer version (also through a reference) or the same one is left alone. */
    @Test
    void neverLowersAVersion() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>newer</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <spring-security.version>7.2.1</spring-security.version>
                            </properties>
                        </project>
                        """,
                        spec -> spec.path("newer/pom.xml")
                ),
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>same</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <spring-security.version>7.2.0</spring-security.version>
                            </properties>
                        </project>
                        """,
                        spec -> spec.path("same/pom.xml")
                ),
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>newer-reference</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>7.2.1</security.line>
                                <spring-security.version>${security.line}</spring-security.version>
                            </properties>
                        </project>
                        """,
                        spec -> spec.path("newer-reference/pom.xml")
                ),
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>unresolved</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <spring-security.version>${security.line}</spring-security.version>
                            </properties>
                        </project>
                        """,
                        spec -> spec.path("unresolved/pom.xml")
                )
        );
    }

    /** A reference to an older version is replaced, as ChangePropertyValue does: the project moves to the new line. */
    @Test
    void replacesAReferenceToAnOlderVersion() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>6.5.11</security.line>
                                <spring-security.version>${security.line}</spring-security.version>
                            </properties>
                        </project>
                        """,
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>6.5.11</security.line>
                                <spring-security.version>7.2.0</spring-security.version>
                            </properties>
                        </project>
                        """
                )
        );
    }

    /** A reference in a profile is resolved in the profile: a newer version there stays, the project one is raised. */
    @Test
    void resolvesAReferenceInItsProfile() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>6.5.11</security.line>
                                <spring-security.version>${security.line}</spring-security.version>
                            </properties>
                            <profiles>
                                <profile>
                                    <id>next</id>
                                    <properties>
                                        <security.line>7.2.1</security.line>
                                        <spring-security.version>${security.line}</spring-security.version>
                                    </properties>
                                </profile>
                            </profiles>
                        </project>
                        """,
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>6.5.11</security.line>
                                <spring-security.version>7.2.0</spring-security.version>
                            </properties>
                            <profiles>
                                <profile>
                                    <id>next</id>
                                    <properties>
                                        <security.line>7.2.1</security.line>
                                        <spring-security.version>${security.line}</spring-security.version>
                                    </properties>
                                </profile>
                            </profiles>
                        </project>
                        """
                )
        );
    }

    /**
     * The value in the pom wins over the resolved model, which an earlier recipe of the same run may have left stale
     * (ChangeTagValue does not update the model).
     */
    @Test
    void resolvesAReferenceFromThePomAsItIsNow() {
        //language=xml
        rewriteRun(
                spec -> spec.recipes(
                        new ChangeTagValue("/project/properties/security.line", "7.1.3", "7.2.1", null),
                        new UpgradeMavenPropertyVersion("spring-security.version", "7.2.0")),
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>7.1.3</security.line>
                                <spring-security.version>${security.line}</spring-security.version>
                            </properties>
                        </project>
                        """,
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>7.2.1</security.line>
                                <spring-security.version>${security.line}</spring-security.version>
                            </properties>
                        </project>
                        """
                )
        );
    }

    /**
     * Maven reads the value of a property with a comment in it, and the last declaration of a repeated one: when the
     * pom does not give a plain value the resolved model decides.
     */
    @Test
    void readsTheValueMavenReads() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>commented</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>6.5.11</security.line>
                            </properties>
                            <profiles>
                                <profile>
                                    <id>next</id>
                                    <activation>
                                        <activeByDefault>true</activeByDefault>
                                    </activation>
                                    <properties>
                                        <security.line>7.2.1<!-- latest --></security.line>
                                        <spring-security.version>${security.line}</spring-security.version>
                                    </properties>
                                </profile>
                            </profiles>
                        </project>
                        """,
                        spec -> spec.path("commented/pom.xml")
                ),
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>repeated</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>6.5.11</security.line>
                                <security.line>7.2.1</security.line>
                                <spring-security.version>${security.line}</spring-security.version>
                            </properties>
                        </project>
                        """,
                        spec -> spec.path("repeated/pom.xml")
                )
        );
    }

    /** A value in the pom that is not a version, a range in a profile, keeps the reference. */
    @Test
    void keepsAReferenceToARange() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>6.5.11</security.line>
                            </properties>
                            <profiles>
                                <profile>
                                    <id>local</id>
                                    <properties>
                                        <security.line>[7.2.1,7.3)</security.line>
                                        <spring-security.version>${security.line}</spring-security.version>
                                    </properties>
                                </profile>
                            </profiles>
                        </project>
                        """
                )
        );
    }

    /** A user property (-Dsecurity.line=7.2.1) that gives a newer version keeps the reference. */
    @Test
    void keepsAReferenceAUserPropertyMakesNewer() {
        //language=xml
        rewriteRun(
                spec -> spec.parser(MavenParser.builder().property("security.line", "7.2.1")),
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <security.line>6.5.11</security.line>
                                <spring-security.version>${security.line}</spring-security.version>
                            </properties>
                        </project>
                        """
                )
        );
    }

    /** A target left unfiltered at build time is not written into a pom. */
    @Test
    void aTargetThatIsNotAVersionIsInvalid() {
        assertTrue(new UpgradeMavenPropertyVersion("spring-boot.version", "@spring-boot-version@").validate().isInvalid());
        assertTrue(new UpgradeMavenPropertyVersion("spring-boot.version", "4.2.@micro@").validate().isInvalid());
        assertTrue(new UpgradeMavenPropertyVersion("spring-boot.version", "4.2.0").validate().isValid());
    }

    @Test
    void otherPropertiesAreLeftAlone() {
        //language=xml
        rewriteRun(
                pomXml(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>my-app</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <spring-security-version>7.1.3</spring-security-version>
                                <spring-batch.version>6.0.6</spring-batch.version>
                            </properties>
                        </project>
                        """
                )
        );
    }
}
