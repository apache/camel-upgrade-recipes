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
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;
import org.openrewrite.test.TypeValidation;

import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.java.Assertions.mavenProject;
import static org.openrewrite.xml.Assertions.xml;
import static org.openrewrite.yaml.Assertions.yaml;

/**
 * Tests for migrating from Camel 4.18.1 to 4.18.3.
 * Most changes are header renames that were introduced in 4.18.x and reused from 4.21 recipes.
 */
public class CamelUpdate418_3Test implements RewriteTest {

    @Override
    public void defaults(RecipeSpec spec) {
        CamelTestUtil.recipe(spec, CamelTestUtil.CamelVersion.v4_18_3)
                .parser(CamelTestUtil.parserFromClasspath(CamelTestUtil.CamelVersion.v4_18_1, "camel-api",
                        "camel-core-model", "camel-support"))
                .typeValidationOptions(TypeValidation.none());
    }

    @Test
    void luceneHeadersMigrationJava() {
        //language=java
        rewriteRun(
                mavenProject("test-lucene",
                        CamelTestUtil.pomXmlSpec("camel-lucene", CamelTestUtil.CamelVersion.v4_18),
                        java(
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        // QUERY is too generic, not migrated to prevent false positives
                                        exchange.getIn().setHeader("QUERY", "lucene query");
                                        // Only Lucene-specific headers are migrated
                                        exchange.getIn().setHeader("RETURN_LUCENE_DOCS", true);
                                    })
                                    .to("lucene:insert");
                            }
                        }
                        """,
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        // QUERY is too generic, not migrated to prevent false positives
                                        exchange.getIn().setHeader("QUERY", "lucene query");
                                        // Only Lucene-specific headers are migrated
                                        exchange.getIn().setHeader("CamelLuceneReturnLuceneDocs", true);
                                    })
                                    .to("lucene:insert");
                            }
                        }
                        """
                )
                )
        );
    }

    @Test
    void jGroupsHeadersMigration() {
        //language=java
        rewriteRun(
                mavenProject("test-jgroups",
                        CamelTestUtil.pomXmlSpec("camel-jgroups", CamelTestUtil.CamelVersion.v4_18),
                        java(
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("JGROUPS_CHANNEL_ADDRESS", "addr1");
                                        exchange.getIn().setHeader("JGROUPS_DEST", "destination");
                                    })
                                    .to("jgroups:clusterName");
                            }
                        }
                        """,
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("CamelJGroupsChannelAddress", "addr1");
                                        exchange.getIn().setHeader("CamelJGroupsDest", "destination");
                                    })
                                    .to("jgroups:clusterName");
                            }
                        }
                        """
                )
                )
        );
    }

    @Test
    void jiraHeadersMigrationJava() {
        //language=java
        rewriteRun(
                mavenProject("test-jira",
                        CamelTestUtil.pomXmlSpec(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>test</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <maven.compiler.release>21</maven.compiler.release>
                            </properties>
                            <repositories>
                                <repository>
                                    <id>atlassian</id>
                                    <url>https://packages.atlassian.com/artifactory/maven-atlassian-all/</url>
                                    <name>atlassian external repo</name>
                                    <snapshots>
                                        <enabled>false</enabled>
                                    </snapshots>
                                    <releases>
                                        <enabled>true</enabled>
                                    </releases>
                                </repository>
                            </repositories>
                            <dependencies>
                                <dependency>
                                    <groupId>org.apache.camel</groupId>
                                    <artifactId>camel-jira</artifactId>
                                    <version>4.18.0</version>
                                </dependency>
                            </dependencies>
                        </project>
                        """, CamelTestUtil.CamelVersion.v4_18.getVersion()
                        ),
                        java(
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("IssueKey", "CAMEL-12345");
                                        exchange.getIn().setHeader("IssueSummary", "Bug fix");
                                        exchange.getIn().setHeader("ProjectKey", "CAMEL");
                                        exchange.getIn().setHeader("linkType", "Relates");
                                        exchange.getIn().setHeader("minutesSpent", 30);
                                    })
                                    .to("jira:addIssue");
                            }
                        }
                        """,
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("CamelJiraIssueKey", "CAMEL-12345");
                                        exchange.getIn().setHeader("CamelJiraIssueSummary", "Bug fix");
                                        exchange.getIn().setHeader("CamelJiraIssueProjectKey", "CAMEL");
                                        exchange.getIn().setHeader("CamelJiraLinkType", "Relates");
                                        exchange.getIn().setHeader("CamelJiraMinutesSpent", 30);
                                    })
                                    .to("jira:addIssue");
                            }
                        }
                        """
                )
                )
        );
    }

    @Test
    void jGroupsRaftHeadersMigration() {
        //language=java
        rewriteRun(
                mavenProject("test-jgroups-raft",
                        CamelTestUtil.pomXmlSpec("camel-jgroups-raft", CamelTestUtil.CamelVersion.v4_18),
                        java(
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("JGROUPSRAFT_SET_OFFSET", 10);
                                        exchange.getIn().setHeader("JGROUPSRAFT_SET_TIMEOUT", 5000);
                                    })
                                    .to("jgroups-raft:cluster");
                            }
                        }
                        """,
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("CamelJGroupsRaftSetOffset", 10);
                                        exchange.getIn().setHeader("CamelJGroupsRaftSetTimeout", 5000);
                                    })
                                    .to("jgroups-raft:cluster");
                            }
                        }
                        """
                )
                )
        );
    }

    @Test
    void shiroHeadersMigration() {
        //language=java
        rewriteRun(
                mavenProject("test-shiro",
                        CamelTestUtil.pomXmlSpec("camel-shiro", CamelTestUtil.CamelVersion.v4_18),
                        java(
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("SHIRO_SECURITY_USERNAME", "admin");
                                        exchange.getIn().setHeader("SHIRO_SECURITY_PASSWORD", "secret");
                                    })
                                    .to("shiro:login");
                            }
                        }
                        """,
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("CamelShiroSecurityUsername", "admin");
                                        exchange.getIn().setHeader("CamelShiroSecurityPassword", "secret");
                                    })
                                    .to("shiro:login");
                            }
                        }
                        """
                )
                )
        );
    }

    @Test
    void solrHeadersMigration() {
        //language=java
        rewriteRun(
                mavenProject("test-solr",
                        CamelTestUtil.pomXmlSpec("camel-solr", CamelTestUtil.CamelVersion.v4_18),
                        java(
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("SolrField.id", "doc123");
                                        exchange.getIn().setHeader("SolrField.name", "Test Document");
                                        exchange.getIn().setHeader("SolrParam.commit", true);
                                        exchange.getIn().setHeader("SolrParam.commitWithin", 1000);
                                    })
                                    .to("solr:http://localhost:8983/solr");
                            }
                        }
                        """,
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("CamelSolrField.id", "doc123");
                                        exchange.getIn().setHeader("CamelSolrField.name", "Test Document");
                                        exchange.getIn().setHeader("CamelSolrParam.commit", true);
                                        exchange.getIn().setHeader("CamelSolrParam.commitWithin", 1000);
                                    })
                                    .to("solr:http://localhost:8983/solr");
                            }
                        }
                        """
                )
                )
        );
    }

    @Test
    void gitHub2HeadersMigrationJava() {
        //language=java
        rewriteRun(
                mavenProject("test-github",
                        CamelTestUtil.pomXmlSpec(
                        """
                        <project>
                            <groupId>com.example</groupId>
                            <artifactId>test</artifactId>
                            <version>1.0.0</version>
                            <properties>
                                <maven.compiler.release>21</maven.compiler.release>
                            </properties>
                            <dependencies>
                                <dependency>
                                    <groupId>org.apache.camel</groupId>
                                    <artifactId>camel-github2</artifactId>
                                    <version>4.18.0</version>
                                </dependency>
                            </dependencies>
                        </project>
                        """, CamelTestUtil.CamelVersion.v4_18.getVersion()
                        ),
                        java(
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("GitHubIssueTitle", "Bug Report");
                                    })
                                    .to("github2:pullRequests");
                            }
                        }
                        """,
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("CamelGitHubIssueTitle", "Bug Report");
                                    })
                                    .to("github2:pullRequests");
                            }
                        }
                        """
                )
                )
        );
    }

    @Test
    void googleCloudHeadersMigrationJava() {
        //language=java
        rewriteRun(
                mavenProject("test-google-cloud",
                        CamelTestUtil.pomXmlSpec("camel-google-functions", CamelTestUtil.CamelVersion.v4_18),
                        java(
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("GoogleCloudFunctionsOperation", "createFunction");
                                    })
                                    .to("google-functions:project");
                            }
                        }
                        """,
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("CamelGoogleCloudFunctionsOperation", "createFunction");
                                    })
                                    .to("google-functions:project");
                            }
                        }
                        """
                )
                )
        );
    }

    @Test
    void mongoDbGridFsHeadersMigrationJava() {
        //language=java
        rewriteRun(
                mavenProject("test-mongodb",
                        CamelTestUtil.pomXmlSpec("camel-mongodb-gridfs", CamelTestUtil.CamelVersion.v4_18),
                        java(
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("gridfs.operation", "create");
                                    })
                                    .to("mongodb-gridfs:mydb");
                            }
                        }
                        """,
                        """
                        import org.apache.camel.Exchange;
                        import org.apache.camel.builder.RouteBuilder;

                        class Test extends RouteBuilder {
                            public void configure() {
                                from("direct:start")
                                    .process(exchange -> {
                                        exchange.getIn().setHeader("CamelGridFsOperation", "create");
                                    })
                                    .to("mongodb-gridfs:mydb");
                            }
                        }
                        """
                )
                )
        );
    }

    @Test
    void openstackHeadersMigrationJava() {
        //language=java
        rewriteRun(
                mavenProject("test-openstack",
                        CamelTestUtil.pomXmlSpec("camel-openstack", CamelTestUtil.CamelVersion.v4_18),
                        java(
                                """
                                import org.apache.camel.Exchange;
                                import org.apache.camel.builder.RouteBuilder;

                                class Test extends RouteBuilder {
                                    public void configure() {
                                        from("direct:start")
                                            .process(exchange -> {
                                                // Generic *Id headers not migrated to prevent false positives
                                                exchange.getIn().setHeader("domainId", "default");
                                                exchange.getIn().setHeader("networkId", "net-123");
                                                // Only OpenStack-specific headers with clear context are migrated
                                                exchange.getIn().setHeader("FlavorId", "m1.small");
                                                exchange.getIn().setHeader("RAM", 2048);
                                                exchange.getIn().setHeader("adminStateUp", true);
                                            })
                                            .to("openstack-nova://host");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.Exchange;
                                import org.apache.camel.builder.RouteBuilder;

                                class Test extends RouteBuilder {
                                    public void configure() {
                                        from("direct:start")
                                            .process(exchange -> {
                                                // Generic *Id headers not migrated to prevent false positives
                                                exchange.getIn().setHeader("domainId", "default");
                                                exchange.getIn().setHeader("networkId", "net-123");
                                                // Only OpenStack-specific headers with clear context are migrated
                                                exchange.getIn().setHeader("CamelOpenstackNovaFlavorId", "m1.small");
                                                exchange.getIn().setHeader("CamelOpenstackNovaRam", 2048);
                                                exchange.getIn().setHeader("CamelOpenstackNeutronAdminStateUp", true);
                                            })
                                            .to("openstack-nova://host");
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void web3jHeadersMigrationJava() {
        //language=java
        rewriteRun(
                mavenProject("test-web3j",
                        CamelTestUtil.pomXmlSpec("camel-web3j", CamelTestUtil.CamelVersion.v4_18),
                        java(
                                """
                                import org.apache.camel.Exchange;
                                import org.apache.camel.builder.RouteBuilder;

                                class Test extends RouteBuilder {
                                    public void configure() {
                                        from("direct:start")
                                            .process(exchange -> {
                                                exchange.getIn().setHeader("FROM_ADDRESS", "0x123");
                                                exchange.getIn().setHeader("TO_ADDRESS", "0x456");
                                                exchange.getIn().setHeader("AT_BLOCK", "latest");
                                            })
                                            .to("web3j://http://localhost:8545");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.Exchange;
                                import org.apache.camel.builder.RouteBuilder;

                                class Test extends RouteBuilder {
                                    public void configure() {
                                        from("direct:start")
                                            .process(exchange -> {
                                                exchange.getIn().setHeader("CamelWeb3jFromAddress", "0x123");
                                                exchange.getIn().setHeader("CamelWeb3jToAddress", "0x456");
                                                exchange.getIn().setHeader("CamelWeb3jAtBlock", "latest");
                                            })
                                            .to("web3j://http://localhost:8545");
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void cxfHeadersMigrationJava() {
        //language=java
        rewriteRun(
                mavenProject("test-cxf",
                        CamelTestUtil.pomXmlSpec("camel-cxf-rest", CamelTestUtil.CamelVersion.v4_18_1),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class CxfRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("cxf:bean:orderService")
                                            .choice()
                                                .when(header("operationName").isEqualTo("placeOrder")).to("direct:place")
                                            .end()
                                            .log("operation ${header.operationName} in ${header.operationNamespace}");

                                        from("direct:call")
                                            .setHeader("operationName", constant("getOrder"))
                                            .setHeader("operationNamespace", constant("http://example.com/orders"))
                                            .to("cxf:bean:orderClient");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class CxfRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("cxf:bean:orderService")
                                            .choice()
                                                .when(header("CamelCxfOperationName").isEqualTo("placeOrder")).to("direct:place")
                                            .end()
                                            .log("operation ${header.CamelCxfOperationName} in ${header.CamelCxfOperationNamespace}");

                                        from("direct:call")
                                            .setHeader("CamelCxfOperationName", constant("getOrder"))
                                            .setHeader("CamelCxfOperationNamespace", constant("http://example.com/orders"))
                                            .to("cxf:bean:orderClient");
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void cxfHeadersMigrationXmlAndYaml() {
        rewriteRun(
                mavenProject("test-cxf-dsl",
                        CamelTestUtil.pomXmlSpec("camel-cxf-rest", CamelTestUtil.CamelVersion.v4_18_1),
                        //language=xml
                        xml(
                                """
                                <routes xmlns="http://camel.apache.org/schema/spring">
                                    <route>
                                        <from uri="direct:call"/>
                                        <setHeader name="operationName">
                                            <constant>getCustomer</constant>
                                        </setHeader>
                                        <to uri="cxfrs:bean:customerClient"/>
                                    </route>
                                </routes>
                                """,
                                """
                                <routes xmlns="http://camel.apache.org/schema/spring">
                                    <route>
                                        <from uri="direct:call"/>
                                        <setHeader name="CamelCxfOperationName">
                                            <constant>getCustomer</constant>
                                        </setHeader>
                                        <to uri="cxfrs:bean:customerClient"/>
                                    </route>
                                </routes>
                                """
                        ),
                        //language=yaml
                        yaml(
                                """
                                - route:
                                    from:
                                      uri: "cxfrs:bean:customerService"
                                      steps:
                                        - toD:
                                            uri: "direct:${header.operationName}"
                                """,
                                """
                                - route:
                                    from:
                                      uri: "cxfrs:bean:customerService"
                                      steps:
                                        - toD:
                                            uri: "direct:${header.CamelCxfOperationName}"
                                """
                        )
                )
        );
    }

    @Test
    void cxfHeadersMigrationEndpointDsl() {
        //language=java
        rewriteRun(
                // camel-endpointdsl 4.0.3 still has the former header name builder methods
                spec -> spec.parser(CamelTestUtil.parserFromClasspath(CamelTestUtil.CamelVersion.v4_18_1, "camel-api",
                        "camel-core-model", "camel-support", "camel-endpointdsl")),
                mavenProject("test-cxf-endpoint-dsl",
                        CamelTestUtil.pomXmlSpec("camel-cxf-rest", CamelTestUtil.CamelVersion.v4_18_1),
                        java(
                                """
                                import org.apache.camel.builder.endpoint.EndpointRouteBuilder;

                                public class CxfDslRoute extends EndpointRouteBuilder {
                                    @Override
                                    public void configure() {
                                        from(direct("call"))
                                            .setHeader(cxf().operationName(), constant("getOrder"))
                                            .setHeader(cxf().operationNamespace(), constant("http://example.com/orders"))
                                            .setHeader(cxfrs().operationName(), constant("getCustomer"))
                                            .to(cxf("bean:orderClient"));
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.endpoint.EndpointRouteBuilder;

                                public class CxfDslRoute extends EndpointRouteBuilder {
                                    @Override
                                    public void configure() {
                                        from(direct("call"))
                                            .setHeader(cxf().cxfOperationName(), constant("getOrder"))
                                            .setHeader(cxf().cxfOperationNamespace(), constant("http://example.com/orders"))
                                            .setHeader(cxfrs().cxfOperationName(), constant("getCustomer"))
                                            .to(cxf("bean:orderClient"));
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void cxfHeadersLeaveMigratedFilesAlone() {
        // a file written for the new names may read an application header named operationName on purpose
        //language=java
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-cxf-migrated",
                        CamelTestUtil.pomXmlSpec("camel-cxf-rest", CamelTestUtil.CamelVersion.v4_18_3),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class JmsToCxfRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("jms:queue:orders")
                                            .setHeader("CamelCxfOperationName", header("operationName"))
                                            .to("cxf:bean:orderClient");
                                    }
                                }
                                """
                        ),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;
                                import org.apache.camel.component.cxf.common.message.CxfConstants;

                                public class JmsToCxfConstantRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("jms:queue:invoices")
                                            .setHeader(CxfConstants.OPERATION_NAME, header("operationName"))
                                            .to("cxf:bean:invoiceClient");
                                    }
                                }
                                """
                        ),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                import static org.apache.camel.component.cxf.common.message.CxfConstants.*;

                                public class JmsToCxfStaticImportRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("jms:queue:refunds")
                                            .setHeader(OPERATION_NAME, header("operationName"))
                                            .to("cxf:bean:refundClient");
                                    }
                                }
                                """
                        ),
                        java(
                                """
                                import org.apache.camel.builder.endpoint.EndpointRouteBuilder;

                                public class JmsToCxfDslRoute extends EndpointRouteBuilder {
                                    @Override
                                    public void configure() {
                                        from(jms("queue:payments"))
                                            .setHeader(cxf().cxfOperationName(), header("operationName"))
                                            .to(cxf("bean:paymentClient"));
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void cxfHeadersRenamedDespiteAnotherConstantsWildcardImport() {
        // only a wildcard import of the Camel CxfConstants counts as migrated, not of a class with a similar name
        //language=java
        rewriteRun(
                mavenProject("test-cxf-other-constants",
                        CamelTestUtil.pomXmlSpec("camel-cxf-rest", CamelTestUtil.CamelVersion.v4_18_1),
                        java(
                                """
                                package example;

                                public class LegacyCxfConstants {
                                    public static final String ORDERS = "direct:orders";
                                }
                                """
                        ),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                import static example.LegacyCxfConstants.*;

                                public class LegacyCxfRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from(ORDERS)
                                            .setHeader("operationName", constant("getOrder"))
                                            .to("cxf:bean:orderClient");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                import static example.LegacyCxfConstants.*;

                                public class LegacyCxfRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from(ORDERS)
                                            .setHeader("CamelCxfOperationName", constant("getOrder"))
                                            .to("cxf:bean:orderClient");
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void cxfHeadersLeaveRoutesWithoutCxfAlone() {
        // a module with camel-cxf may have other routes that use an application header named operationName
        //language=java
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-cxf-other-routes",
                        CamelTestUtil.pomXmlSpec("camel-cxf-rest", CamelTestUtil.CamelVersion.v4_18_1),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class DispatchRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("jms:queue:commands")
                                            .toD("direct:${header.operationName}");
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void preconditionBlocksCxfHeadersWithoutDependency() {
        //language=java
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-no-cxf",
                        CamelTestUtil.pomXmlSpec("camel-http", CamelTestUtil.CamelVersion.v4_18_1),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class HttpRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:call")
                                            .setHeader("operationName", constant("getOrder"))
                                            .to("http://example.com/orders");
                                    }
                                }
                                """
                        )
                )
        );
    }
}
