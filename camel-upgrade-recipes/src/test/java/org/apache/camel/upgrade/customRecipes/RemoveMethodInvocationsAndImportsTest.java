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
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import static org.openrewrite.groovy.Assertions.groovy;
import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.kotlin.Assertions.kotlin;

class RemoveMethodInvocationsAndImportsTest implements RewriteTest {

    @Override
    public void defaults(RecipeSpec spec) {
        spec.recipe(new RemoveMethodInvocationsAndImports("java.util.logging.Logger log(..)"));
    }

    @Test
    void removesTheCallAndTheImportOnlyItUsedInJava() {
        rewriteRun(
                //language=java
                java(
                        """
                        import java.util.logging.Level;
                        import java.util.logging.Logger;

                        class Step {
                            void process(Logger logger) {
                                System.out.println("processed");
                                logger.log(Level.INFO, "processed");
                            }
                        }
                        """,
                        """
                        import java.util.logging.Logger;

                        class Step {
                            void process(Logger logger) {
                                System.out.println("processed");
                            }
                        }
                        """
                )
        );
    }

    @Test
    void keepsAnImportThatOtherCodeStillUses() {
        rewriteRun(
                //language=java
                java(
                        """
                        import java.util.logging.Level;
                        import java.util.logging.Logger;

                        class Step {
                            void process(Logger logger) {
                                logger.setLevel(Level.FINE);
                                logger.log(Level.INFO, "processed");
                            }
                        }
                        """,
                        """
                        import java.util.logging.Level;
                        import java.util.logging.Logger;

                        class Step {
                            void process(Logger logger) {
                                logger.setLevel(Level.FINE);
                            }
                        }
                        """
                )
        );
    }

    @Test
    void removesTheCallAndTheImportOnlyItUsedInKotlin() {
        rewriteRun(
                //language=kotlin
                kotlin(
                        """
                        import java.util.logging.Level
                        import java.util.logging.Logger

                        class Step {
                            fun process(logger: Logger) {
                                println("processed")
                                logger.log(Level.INFO, "processed")
                            }
                        }
                        """,
                        """
                        import java.util.logging.Logger

                        class Step {
                            fun process(logger: Logger) {
                                println("processed")
                            }
                        }
                        """
                )
        );
    }

    @Test
    void removesTheCallAndTheImportOnlyItUsedInGroovy() {
        rewriteRun(
                //language=groovy
                groovy(
                        """
                        import java.util.logging.Level
                        import java.util.logging.Logger

                        class Step {
                            void process(Logger logger) {
                                println "processed"
                                logger.log(Level.INFO, "processed")
                            }
                        }
                        """,
                        """
                        import java.util.logging.Logger

                        class Step {
                            void process(Logger logger) {
                                println "processed"
                            }
                        }
                        """
                )
        );
    }
}
