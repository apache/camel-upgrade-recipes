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

import java.util.List;

import org.apache.camel.upgrade.camel418_6.FlagEndpointUri;
import org.apache.camel.upgrade.camel418_6.FlagTypeOrMethodUse;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.openrewrite.DocumentExample;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;
import org.openrewrite.test.TypeValidation;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.java.Assertions.mavenProject;
import static org.openrewrite.xml.Assertions.xml;
import static org.openrewrite.yaml.Assertions.yaml;

/**
 * Tests for migrating from Camel 4.18.5 to 4.18.6: the remaining camel-openstack Swift header names (CAMEL-25895) and
 * the pubnub override channel (CAMEL-25888), which also ship in 4.22.3 and 4.24.0, and the Bouncy Castle 1.85
 * parameter spec migration of camel-pqc, which 4.22.2 and 4.23.0 reference. The Swift Endpoint DSL header builders and
 * PubNubConstants.CHANNEL are the same in 4.18.5 and 4.22, so the 4.22 jars are on the parser classpath; Bouncy Castle
 * 1.85 has both the BCPQC and the BC parameter spec classes.
 */
public class CamelUpdate418_6Test implements RewriteTest {

    private static final String JAXB_COMMENT = " CAMEL-27052: since Camel 4.18.6, 4.22.3 and 4.24.0 the JAXB data format ignores this header unless its allowPartClassFromHeader option is true (xml.in/xml.out.allowPartClassFromHeader with REST binding); otherwise its partClass and partNamespace apply.";
    private static final String SMPP_COMMENT = " CAMEL-27227: since Camel 4.18.6, 4.22.3 and 4.24.0 the smpp producer connects with its systemId and password options and ignores this header, which it used only with lazySessionCreation=true and both CamelSmppSystemId and CamelSmppPassword set, unless allowSystemIdAndPasswordFromHeaders=true is set on the endpoint or the component.";
    private static final String REDIS_COMMENT = " CAMEL-27225: since Camel 4.18.6, 4.22.3 and 4.24.0 this repository stores exchanges in Java serialization, read through its deserializationFilter, and does not read the entries stored by older versions: complete the aggregations before upgrading, or set its codec to the one the old entries were written with (the codec of the Redisson client, by default new org.redisson.codec.Kryo5Codec()) until they are gone.";
    private static final String NETTY_COMMENT = " CAMEL-26587: since Camel 4.18.6, 4.22.3 and 4.24.0 this method no longer unmarshals a DefaultExchangeHolder: call the overload that takes the NettyEndpoint, whose transferExchange option decides.";
    private static final String DYNAMIC_COMMENT = " CAMEL-27160: since Camel 4.18.6, 4.22.3 and 4.24.0 the options of an endpoint computed per message are bound as literal text: #class: and #property: values are not resolved, and $simple{...} in RAW() is not evaluated. Register a bean and refer to it with #bean:, or use a {{...}} property placeholder.";
    private static final String PUBNUB_REMOVE_COMMENT = " CAMEL-25888: since Camel 4.18.6, 4.22.3 and 4.24.0 the pubnub producer takes the channel from CamelPubNubOverrideChannel, which this upgrade set instead of CamelPubNubChannel. If this removes the channel the route set, so that a producer after it uses the channel of its endpoint, remove CamelPubNubOverrideChannel (also keep removing CamelPubNubChannel on an exchange from a pubnub consumer, which sets it).";
    private static final String WHATSAPP_COMMENT = " CAMEL-26281: since Camel 4.18.6, 4.22.3 and 4.24.0 a whatsapp webhook verifies the X-Hub-Signature-256 of every event with webhookSecret and fails to start without it: set webhookSecret to the app secret, or webhookVerification=false to accept unverified events.";

    @Override
    public void defaults(RecipeSpec spec) {
        CamelTestUtil.recipe(spec, CamelTestUtil.CamelVersion.v4_18_6)
                .parser(CamelTestUtil.parserFromClasspath(CamelTestUtil.CamelVersion.v4_22, "camel-api", "camel-core-model", "camel-support", "camel-endpointdsl", "camel-pubnub", "bcprov-jdk18on"))
                .typeValidationOptions(TypeValidation.none());
    }

    @DocumentExample
    @Test
    void openstackSwiftHeadersJava() {
        //language=java
        rewriteRun(
                mavenProject("test-openstack",
                        CamelTestUtil.pomXmlSpec("camel-openstack", CamelTestUtil.CamelVersion.v4_18_5),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class SwiftRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:container")
                                            .setHeader("X-Container-Read", constant(".r:*"))
                                            .setHeader("X-Container-Write", constant("admin"))
                                            .setHeader("X-Versions-Location", constant("versions"))
                                            .setHeader("X-Container-Meta-", constant(java.util.Map.of("k", "v")))
                                            .setHeader("X-Container-Meta-Color", constant("blue"))
                                            .to("openstack-swift:localhost");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class SwiftRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:container")
                                            .setHeader("CamelOpenstackSwiftContainerRead", constant(".r:*"))
                                            .setHeader("CamelOpenstackSwiftContainerWrite", constant("admin"))
                                            .setHeader("CamelOpenstackSwiftVersionsLocation", constant("versions"))
                                            .setHeader("CamelOpenstackSwiftContainerMetadata", constant(java.util.Map.of("k", "v")))
                                            .setHeader("X-Container-Meta-Color", constant("blue"))
                                            .to("openstack-swift:localhost");
                                    }
                                }
                                """
                        ),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.endpoint.EndpointRouteBuilder;

                                public class SwiftEndpointDslRoute extends EndpointRouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:container")
                                            .setHeader(openstackSwift().xContainerRead(), constant(".r:*"))
                                            .setHeader(openstackSwift().xContainerWrite(), constant("admin"))
                                            .setHeader(openstackSwift().xVersionsLocation(), constant("versions"))
                                            .setHeader(openstackSwift().xContainerMeta(), constant("m"))
                                            .to(openstackSwift("localhost"));
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.endpoint.EndpointRouteBuilder;

                                public class SwiftEndpointDslRoute extends EndpointRouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:container")
                                            .setHeader(openstackSwift().openstackSwiftContainerRead(), constant(".r:*"))
                                            .setHeader(openstackSwift().openstackSwiftContainerWrite(), constant("admin"))
                                            .setHeader(openstackSwift().openstackSwiftVersionsLocation(), constant("versions"))
                                            .setHeader(openstackSwift().openstackSwiftContainerMetadata(), constant("m"))
                                            .to(openstackSwift("localhost"));
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void openstackSwiftHeadersXml() {
        //language=xml
        rewriteRun(
                mavenProject("test-openstack-xml",
                        CamelTestUtil.pomXmlSpec("camel-openstack", CamelTestUtil.CamelVersion.v4_18_5),
                        xml(
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="direct:container"/>
                                    <setHeader name="X-Container-Meta-">
                                        <simple>${body}</simple>
                                    </setHeader>
                                    <setHeader name="X-Versions-Location">
                                        <constant>versions</constant>
                                    </setHeader>
                                    <setHeader name="X-Container-Read">
                                        <constant>.r:*</constant>
                                    </setHeader>
                                    <setHeader name="X-Container-Write">
                                        <constant>admin</constant>
                                    </setHeader>
                                    <log message="read ACL ${header.X-Container-Read}"/>
                                    <to uri="openstack-swift:localhost"/>
                                </route>
                                """,
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="direct:container"/>
                                    <setHeader name="CamelOpenstackSwiftContainerMetadata">
                                        <simple>${body}</simple>
                                    </setHeader>
                                    <setHeader name="CamelOpenstackSwiftVersionsLocation">
                                        <constant>versions</constant>
                                    </setHeader>
                                    <setHeader name="CamelOpenstackSwiftContainerRead">
                                        <constant>.r:*</constant>
                                    </setHeader>
                                    <setHeader name="CamelOpenstackSwiftContainerWrite">
                                        <constant>admin</constant>
                                    </setHeader>
                                    <log message="read ACL ${header.CamelOpenstackSwiftContainerRead}"/>
                                    <to uri="openstack-swift:localhost"/>
                                </route>
                                """
                        )
                )
        );
    }

    @Test
    void openstackSwiftHeadersYaml() {
        //language=yaml
        rewriteRun(
                mavenProject("test-openstack-yaml",
                        CamelTestUtil.pomXmlSpec("camel-openstack", CamelTestUtil.CamelVersion.v4_18_5),
                        yaml(
                                """
                                - route:
                                    from:
                                      uri: "direct:container"
                                      steps:
                                        - setHeader:
                                            name: X-Container-Write
                                            constant: admin
                                        - setHeader:
                                            name: X-Versions-Location
                                            constant: versions
                                        - removeHeader:
                                            name: X-Container-Read
                                        - log: "write ACL ${header.X-Container-Write}"
                                        - to: "openstack-swift:localhost"
                                """,
                                """
                                - route:
                                    from:
                                      uri: "direct:container"
                                      steps:
                                        - setHeader:
                                            name: CamelOpenstackSwiftContainerWrite
                                            constant: admin
                                        - setHeader:
                                            name: CamelOpenstackSwiftVersionsLocation
                                            constant: versions
                                        - removeHeader:
                                            name: CamelOpenstackSwiftContainerRead
                                        - log: "write ACL ${header.CamelOpenstackSwiftContainerWrite}"
                                        - to: "openstack-swift:localhost"
                                """
                        )
                )
        );
    }

    @Test
    void openstackSwiftHeadersSimpleInJava() {
        //language=java
        rewriteRun(
                mavenProject("test-openstack-simple",
                        CamelTestUtil.pomXmlSpec("camel-openstack", CamelTestUtil.CamelVersion.v4_18_5),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class SwiftLogRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:container")
                                            .log("versions in ${header.X-Versions-Location}")
                                            .to("openstack-swift:localhost");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class SwiftLogRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:container")
                                            .log("versions in ${header.CamelOpenstackSwiftVersionsLocation}")
                                            .to("openstack-swift:localhost");
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void preconditionBlocksOpenstackSwiftWithoutDependency() {
        //language=java
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-no-openstack",
                        CamelTestUtil.pomXmlSpec("camel-core", CamelTestUtil.CamelVersion.v4_18_5),
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class HttpRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:container")
                                            .setHeader("X-Container-Read", constant(".r:*"))
                                            .to("http://swift-proxy/v1/container");
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void preconditionBlocksOpenstackSwiftXmlWithoutDependency() {
        //language=xml
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-no-openstack-xml",
                        CamelTestUtil.pomXmlSpec("camel-http", CamelTestUtil.CamelVersion.v4_18_5),
                        xml(
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="direct:container"/>
                                    <setHeader name="X-Container-Read">
                                        <constant>.r:*</constant>
                                    </setHeader>
                                    <to uri="http://swift-proxy/v1/container"/>
                                </route>
                                """
                        )
                )
        );
    }

    @Test
    void pubNubOverrideChannelJava() {
        rewriteRun(
                mavenProject("test-pubnub",
                        CamelTestUtil.pomXmlSpec("camel-pubnub", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;
                                import org.apache.camel.component.pubnub.PubNubConstants;

                                public class PubNubRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("pubnub:in")
                                            .log("received on ${header.CamelPubNubChannel}")
                                            .filter(header("CamelPubNubChannel").isEqualTo("in"))
                                            .setHeader("CamelPubNubChannel", constant("out"))
                                            .setHeader(PubNubConstants.CHANNEL, constant("out"))
                                            .process(exchange -> {
                                                String from = exchange.getIn().getHeader("CamelPubNubChannel", String.class);
                                                exchange.getIn().setHeader("CamelPubNubChannel", from + "-copy");
                                            })
                                            .to("pubnub:out");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;
                                import org.apache.camel.component.pubnub.PubNubConstants;

                                public class PubNubRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("pubnub:in")
                                            .log("received on ${header.CamelPubNubChannel}")
                                            .filter(header("CamelPubNubChannel").isEqualTo("in"))
                                            .setHeader("CamelPubNubOverrideChannel", constant("out"))
                                            .setHeader(PubNubConstants.OVERRIDE_CHANNEL, constant("out"))
                                            .process(exchange -> {
                                                String from = exchange.getIn().getHeader("CamelPubNubChannel", String.class);
                                                exchange.getIn().setHeader("CamelPubNubOverrideChannel", from + "-copy");
                                            })
                                            .to("pubnub:out");
                                    }
                                }
                                """
                        ),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.endpoint.EndpointRouteBuilder;

                                public class PubNubDslRoute extends EndpointRouteBuilder {
                                    @Override
                                    public void configure() {
                                        from(pubnub("in"))
                                            .setHeader(pubnub().pubNubChannel(), constant("out"))
                                            .to(pubnub("out"));
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.endpoint.EndpointRouteBuilder;

                                public class PubNubDslRoute extends EndpointRouteBuilder {
                                    @Override
                                    public void configure() {
                                        from(pubnub("in"))
                                            .setHeader(pubnub().pubNubOverrideChannel(), constant("out"))
                                            .to(pubnub("out"));
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void pubNubOverrideChannelXmlAndYaml() {
        rewriteRun(
                mavenProject("test-pubnub-dsl",
                        CamelTestUtil.pomXmlSpec("camel-pubnub", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=xml
                        xml(
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="pubnub:in"/>
                                    <log message="received on ${header.CamelPubNubChannel}"/>
                                    <setHeader name="CamelPubNubChannel">
                                        <constant>out</constant>
                                    </setHeader>
                                    <to uri="pubnub:out"/>
                                </route>
                                """,
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="pubnub:in"/>
                                    <log message="received on ${header.CamelPubNubChannel}"/>
                                    <setHeader name="CamelPubNubOverrideChannel">
                                        <constant>out</constant>
                                    </setHeader>
                                    <to uri="pubnub:out"/>
                                </route>
                                """
                        ),
                        //language=yaml
                        yaml(
                                """
                                - route:
                                    from:
                                      uri: "pubnub:in"
                                      steps:
                                        - removeHeader:
                                            name: CamelPubNubChannel
                                        - setHeader:
                                            name: CamelPubNubChannel
                                            simple: "${header.CamelPubNubChannel}-copy"
                                        - to:
                                            uri: "pubnub:out"
                                """,
                                """
                                - route:
                                    from:
                                      uri: "pubnub:in"
                                      steps:
                                        #%s
                                        - removeHeader:
                                            name: CamelPubNubChannel
                                        - setHeader:
                                            name: CamelPubNubOverrideChannel
                                            simple: "${header.CamelPubNubChannel}-copy"
                                        - to:
                                            uri: "pubnub:out"
                                """.formatted(PUBNUB_REMOVE_COMMENT)
                        )
                )
        );
    }

    @Test
    void pubNubOverrideChannelPrefixedXmlAndMessageSubtype() {
        rewriteRun(
                mavenProject("test-pubnub-prefixed",
                        CamelTestUtil.pomXmlSpec("camel-pubnub", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.support.DefaultMessage;

                                public class PubNubMessages {
                                    void route(DefaultMessage message) {
                                        message.setHeader("CamelPubNubChannel", "out");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.support.DefaultMessage;

                                public class PubNubMessages {
                                    void route(DefaultMessage message) {
                                        message.setHeader("CamelPubNubOverrideChannel", "out");
                                    }
                                }
                                """
                        ),
                        //language=xml
                        xml(
                                """
                                <c:routes xmlns:c="http://camel.apache.org/schema/spring">
                                    <c:route>
                                        <c:from uri="pubnub:in"/>
                                        <c:setHeader name="CamelPubNubChannel">
                                            <c:constant>out</c:constant>
                                        </c:setHeader>
                                        <c:to uri="pubnub:out"/>
                                    </c:route>
                                </c:routes>
                                """,
                                """
                                <c:routes xmlns:c="http://camel.apache.org/schema/spring">
                                    <c:route>
                                        <c:from uri="pubnub:in"/>
                                        <c:setHeader name="CamelPubNubOverrideChannel">
                                            <c:constant>out</c:constant>
                                        </c:setHeader>
                                        <c:to uri="pubnub:out"/>
                                    </c:route>
                                </c:routes>
                                """
                        )
                )
        );
    }

    @Test
    void pubNubOverrideChannelIsIdempotent() {
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-pubnub-idempotent",
                        CamelTestUtil.pomXmlSpec("camel-pubnub", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=xml
                        xml(
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="direct:in"/>
                                    <setHeader name="CamelPubNubOverrideChannel">
                                        <constant>out</constant>
                                    </setHeader>
                                    <to uri="pubnub:out"/>
                                </route>
                                """
                        )
                )
        );
    }

    @Test
    void pubNubWithoutDependencyIsUntouched() {
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-no-pubnub",
                        CamelTestUtil.pomXmlSpec("camel-core", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class OtherRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:in").setHeader("CamelPubNubChannel", constant("out")).to("mock:out");
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void migratePqcParameterSpecs() {
        rewriteRun(
                mavenProject("test-pqc",
                        CamelTestUtil.pomXmlSpec("camel-pqc", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.bouncycastle.pqc.jcajce.spec.DilithiumParameterSpec;
                                import org.bouncycastle.pqc.jcajce.spec.KyberParameterSpec;
                                import org.bouncycastle.pqc.jcajce.spec.SPHINCSPlusParameterSpec;

                                public class KeyMaterial {
                                    private DilithiumParameterSpec dilithium = DilithiumParameterSpec.dilithium3;
                                    private KyberParameterSpec kyber = KyberParameterSpec.kyber768;
                                    private SPHINCSPlusParameterSpec sphincs = SPHINCSPlusParameterSpec.sha2_128s;
                                    private SPHINCSPlusParameterSpec sphincsShake = SPHINCSPlusParameterSpec.shake_256f;
                                }
                                """,
                                """
                                import org.bouncycastle.jcajce.spec.MLDSAParameterSpec;
                                import org.bouncycastle.jcajce.spec.MLKEMParameterSpec;
                                import org.bouncycastle.jcajce.spec.SLHDSAParameterSpec;

                                public class KeyMaterial {
                                    private MLDSAParameterSpec dilithium = MLDSAParameterSpec.ml_dsa_65;
                                    private MLKEMParameterSpec kyber = MLKEMParameterSpec.ml_kem_768;
                                    private SLHDSAParameterSpec sphincs = SLHDSAParameterSpec.slh_dsa_sha2_128s;
                                    private SLHDSAParameterSpec sphincsShake = SLHDSAParameterSpec.slh_dsa_shake_256f;
                                }
                                """
                        )
                )
        );
    }

    @Test
    void pqcCmceAndFrodoStayOnBcpqcIn4186() {
        // camel-pqc 4.18.6 still uses the BCPQC CMCE and Frodo classes; only 4.22.2 and 4.23.0 move them, so the
        // 4.22 LTS and latest chains, which run camel422_2, do migrate them (see CamelUpdate422_2Test)
        String overridden = System.getProperty(CamelTestUtil.PROPERTY_USE_RECIPE);
        Assumptions.assumeTrue(!CamelTestUtil.isRecipeOverridden()
                               || "org.apache.camel.upgrade.Camel418LTSMigrationRecipe".equals(overridden));
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-pqc-kem",
                        CamelTestUtil.pomXmlSpec("camel-pqc", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.bouncycastle.pqc.jcajce.spec.CMCEParameterSpec;
                                import org.bouncycastle.pqc.jcajce.spec.FrodoParameterSpec;

                                public class KemMaterial {
                                    private CMCEParameterSpec cmce;
                                    private FrodoParameterSpec frodo;
                                }
                                """
                        )
                )
        );
    }

    @Test
    void preconditionBlocksPqcSpecsWithoutDependency() {
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-no-pqc",
                        CamelTestUtil.pomXmlSpec("camel-core", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.bouncycastle.pqc.jcajce.spec.KyberParameterSpec;

                                public class KeyMaterial {
                                    private KyberParameterSpec kyber = KyberParameterSpec.kyber768;
                                }
                                """
                        )
                )
        );
    }

    @Test
    void flagJaxbPartClassHeadersJava() {
        rewriteRun(
                mavenProject("test-jaxb",
                        CamelTestUtil.pomXmlSpec("camel-jaxb", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;
                                import org.apache.camel.converter.jaxb.JaxbConstants;

                                public class JaxbRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:marshal")
                                            .setHeader("CamelJaxbPartClass", constant("com.example.Order"))
                                            .setHeader(JaxbConstants.JAXB_PART_NAMESPACE, constant("{urn:orders}order"))
                                            .log("part class ${header.CamelJaxbPartClass}")
                                            .marshal().jaxb("com.example");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;
                                import org.apache.camel.converter.jaxb.JaxbConstants;

                                public class JaxbRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:marshal")
                                            .setHeader(/*%1$s*/"CamelJaxbPartClass", constant("com.example.Order"))
                                            .setHeader(/*%1$s*/JaxbConstants.JAXB_PART_NAMESPACE, constant("{urn:orders}order"))
                                            .log("part class ${header.CamelJaxbPartClass}")
                                            .marshal().jaxb("com.example");
                                    }
                                }
                                """.formatted(JAXB_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagJaxbPartClassHeadersXmlAndYaml() {
        rewriteRun(
                mavenProject("test-jaxb-dsl",
                        CamelTestUtil.pomXmlSpec("camel-jaxb", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=xml
                        xml(
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="direct:marshal"/>
                                    <setHeader name="CamelJaxbPartClass">
                                        <constant>com.example.Order</constant>
                                    </setHeader>
                                    <to uri="mock:out"/>
                                </route>
                                """,
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="direct:marshal"/>
                                    <!--%1$s-->
                                    <setHeader name="CamelJaxbPartClass">
                                        <constant>com.example.Order</constant>
                                    </setHeader>
                                    <to uri="mock:out"/>
                                </route>
                                """.formatted(JAXB_COMMENT)
                        ),
                        //language=yaml
                        yaml(
                                """
                                - route:
                                    from:
                                      uri: "direct:marshal"
                                      steps:
                                        - setHeader:
                                            constant: "com.example.Order"
                                            name: CamelJaxbPartClass
                                        - to:
                                            uri: "mock:out"
                                """,
                                """
                                - route:
                                    from:
                                      uri: "direct:marshal"
                                      steps:
                                        - setHeader:
                                            constant: "com.example.Order"
                                            #%1$s
                                            name: CamelJaxbPartClass
                                        - to:
                                            uri: "mock:out"
                                """.formatted(JAXB_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagSmppCredentialHeaders() {
        rewriteRun(
                mavenProject("test-smpp",
                        CamelTestUtil.pomXmlSpec("camel-smpp", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;
                                import org.apache.camel.component.smpp.SmppConstants;

                                public class SmppRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:sms")
                                            .setHeader(SmppConstants.SYSTEM_ID, simple("${header.tenantId}"))
                                            .process(exchange -> exchange.getIn().setHeader("CamelSmppPassword", "secret"))
                                            .setHeader(SmppConstants.DEST_ADDR, constant("12345"))
                                            .to("smpp://smsc?lazySessionCreation=true");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;
                                import org.apache.camel.component.smpp.SmppConstants;

                                public class SmppRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:sms")
                                            .setHeader(/*%1$s*/SmppConstants.SYSTEM_ID, simple("${header.tenantId}"))
                                            .process(exchange -> exchange.getIn().setHeader(/*%1$s*/"CamelSmppPassword", "secret"))
                                            .setHeader(SmppConstants.DEST_ADDR, constant("12345"))
                                            .to("smpp://smsc?lazySessionCreation=true");
                                    }
                                }
                                """.formatted(SMPP_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagRedisAggregationRepository() {
        rewriteRun(
                mavenProject("test-redis",
                        CamelTestUtil.pomXmlSpec("camel-redis", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;
                                import org.apache.camel.component.redis.processor.aggregate.RedisAggregationRepository;

                                public class AggregateRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        RedisAggregationRepository repository = new RedisAggregationRepository("orders", "localhost:6379");
                                        from("direct:in")
                                            .aggregate(header("orderId"), (oldExchange, newExchange) -> newExchange)
                                                .aggregationRepository(repository)
                                                .completionSize(3)
                                            .to("mock:out");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;
                                import org.apache.camel.component.redis.processor.aggregate.RedisAggregationRepository;

                                public class AggregateRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        RedisAggregationRepository repository = /*%1$s*/new RedisAggregationRepository("orders", "localhost:6379");
                                        from("direct:in")
                                            .aggregate(header("orderId"), (oldExchange, newExchange) -> newExchange)
                                                .aggregationRepository(repository)
                                                .completionSize(3)
                                            .to("mock:out");
                                    }
                                }
                                """.formatted(REDIS_COMMENT)
                        ),
                        //language=yaml
                        yaml(
                                """
                                - beans:
                                    - name: ordersRepository
                                      type: org.apache.camel.component.redis.processor.aggregate.RedisAggregationRepository
                                      constructors:
                                        "0": orders
                                        "1": "localhost:6379"
                                """,
                                """
                                - beans:
                                    - name: ordersRepository
                                      #%1$s
                                      type: org.apache.camel.component.redis.processor.aggregate.RedisAggregationRepository
                                      constructors:
                                        "0": orders
                                        "1": "localhost:6379"
                                """.formatted(REDIS_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagNettyPayloadHelperWithoutEndpoint() {
        rewriteRun(
                mavenProject("test-netty",
                        CamelTestUtil.pomXmlSpec("camel-netty", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.Exchange;
                                import org.apache.camel.component.netty.NettyEndpoint;
                                import org.apache.camel.component.netty.NettyPayloadHelper;

                                import static org.apache.camel.component.netty.NettyPayloadHelper.setOut;

                                public class PayloadCodec {
                                    void read(Exchange exchange, Object payload) {
                                        NettyPayloadHelper.setIn(exchange, payload);
                                    }

                                    void write(Exchange exchange, Object payload) {
                                        setOut(exchange, payload);
                                    }

                                    void reply(NettyEndpoint endpoint, Exchange exchange, Object payload) {
                                        NettyPayloadHelper.setOut(endpoint, exchange, payload);
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.Exchange;
                                import org.apache.camel.component.netty.NettyEndpoint;
                                import org.apache.camel.component.netty.NettyPayloadHelper;

                                import static org.apache.camel.component.netty.NettyPayloadHelper.setOut;

                                public class PayloadCodec {
                                    void read(Exchange exchange, Object payload) {
                                        /*%1$s*/NettyPayloadHelper.setIn(exchange, payload);
                                    }

                                    void write(Exchange exchange, Object payload) {
                                        /*%1$s*/setOut(exchange, payload);
                                    }

                                    void reply(NettyEndpoint endpoint, Exchange exchange, Object payload) {
                                        NettyPayloadHelper.setOut(endpoint, exchange, payload);
                                    }
                                }
                                """.formatted(NETTY_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagRedisAndNettyTyped() {
        // camel-redis and camel-netty on the parser classpath: the typed matchers run, not the untyped fallback
        rewriteRun(
                spec -> spec.parser(CamelTestUtil.parserFromClasspath(CamelTestUtil.CamelVersion.v4_22, "camel-api", "camel-support", "camel-redis", "camel-netty")),
                mavenProject("test-redis-typed",
                        CamelTestUtil.pomXmlSpec("camel-redis", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.component.redis.processor.aggregate.RedisAggregationRepository;

                                public class Repositories {
                                    RedisAggregationRepository orders() {
                                        return new RedisAggregationRepository("orders", "localhost:6379");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.component.redis.processor.aggregate.RedisAggregationRepository;

                                public class Repositories {
                                    RedisAggregationRepository orders() {
                                        return /*%1$s*/new RedisAggregationRepository("orders", "localhost:6379");
                                    }
                                }
                                """.formatted(REDIS_COMMENT)
                        )
                ),
                mavenProject("test-netty-typed",
                        CamelTestUtil.pomXmlSpec("camel-netty", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.Exchange;
                                import org.apache.camel.component.netty.NettyPayloadHelper;

                                public class PayloadReader {
                                    void read(Exchange exchange, Object payload) {
                                        NettyPayloadHelper.setIn(exchange, payload);
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.Exchange;
                                import org.apache.camel.component.netty.NettyPayloadHelper;

                                public class PayloadReader {
                                    void read(Exchange exchange, Object payload) {
                                        /*%1$s*/NettyPayloadHelper.setIn(exchange, payload);
                                    }
                                }
                                """.formatted(NETTY_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagRedisAggregationRepositoryXmlBean() {
        rewriteRun(
                mavenProject("test-redis-xml",
                        CamelTestUtil.pomXmlSpec("camel-redis", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=xml
                        xml(
                                """
                                <beans xmlns="http://www.springframework.org/schema/beans">
                                    <bean id="ordersRepository" class="org.apache.camel.component.redis.processor.aggregate.RedisAggregationRepository">
                                        <constructor-arg value="orders"/>
                                        <constructor-arg value="localhost:6379"/>
                                    </bean>
                                    <bean id="other" class="org.example.OtherRepository"/>
                                </beans>
                                """,
                                """
                                <beans xmlns="http://www.springframework.org/schema/beans">
                                    <!--%1$s-->
                                    <bean id="ordersRepository" class="org.apache.camel.component.redis.processor.aggregate.RedisAggregationRepository">
                                        <constructor-arg value="orders"/>
                                        <constructor-arg value="localhost:6379"/>
                                    </bean>
                                    <bean id="other" class="org.example.OtherRepository"/>
                                </beans>
                                """.formatted(REDIS_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagDynamicEndpointOptionValuesJava() {
        rewriteRun(
                mavenProject("test-dynamic",
                        CamelTestUtil.pomXmlSpec("camel-core", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class DynamicRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:audit")
                                            .to("log:static?exchangeFormatter=#class:com.foo.MyFormatter")
                                            .toD("log:audit?exchangeFormatter=#class:com.foo.MyFormatter&marker=${header.customer}")
                                            .toD("log:audit?exchangeFormatter=#bean:myFormatter&marker=${header.customer}")
                                            .toD("log:out", "log:a?exchangeFormatter=#class:com.foo.NotAUri", "result")
                                            .enrich(simple("ftp:joe@${header.host}?password=RAW(pre-$simple{env:FTP_PASSWORD})"))
                                            .enrich("direct:lookup", (original, resource) -> {
                                                original.getIn().setHeader("next", "log:x?exchangeFormatter=#class:com.foo.Other");
                                                return original;
                                            })
                                            .recipientList(simple("sql:${header.query}?dataSource=#property:ds"));
                                        Audit.toD("log:audit?exchangeFormatter=#class:com.foo.MyFormatter");
                                    }

                                    static class Audit {
                                        static void toD(String uri) {
                                        }
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class DynamicRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:audit")
                                            .to("log:static?exchangeFormatter=#class:com.foo.MyFormatter")
                                            .toD(/*%1$s*/"log:audit?exchangeFormatter=#class:com.foo.MyFormatter&marker=${header.customer}")
                                            .toD("log:audit?exchangeFormatter=#bean:myFormatter&marker=${header.customer}")
                                            .toD("log:out", "log:a?exchangeFormatter=#class:com.foo.NotAUri", "result")
                                            .enrich(simple(/*%1$s*/"ftp:joe@${header.host}?password=RAW(pre-$simple{env:FTP_PASSWORD})"))
                                            .enrich("direct:lookup", (original, resource) -> {
                                                original.getIn().setHeader("next", "log:x?exchangeFormatter=#class:com.foo.Other");
                                                return original;
                                            })
                                            .recipientList(simple(/*%1$s*/"sql:${header.query}?dataSource=#property:ds"));
                                        Audit.toD("log:audit?exchangeFormatter=#class:com.foo.MyFormatter");
                                    }

                                    static class Audit {
                                        static void toD(String uri) {
                                        }
                                    }
                                }
                                """.formatted(DYNAMIC_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagDynamicEndpointOptionValuesXmlAndYaml() {
        rewriteRun(
                mavenProject("test-dynamic-dsl",
                        CamelTestUtil.pomXmlSpec("camel-core", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=xml
                        xml(
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="direct:audit"/>
                                    <toD uri="log:audit?exchangeFormatter=#class:com.foo.MyFormatter&amp;marker=${header.customer}"/>
                                    <to uri="log:static?exchangeFormatter=#class:com.foo.MyFormatter"/>
                                </route>
                                """,
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="direct:audit"/>
                                    <!--%1$s-->
                                    <toD uri="log:audit?exchangeFormatter=#class:com.foo.MyFormatter&amp;marker=${header.customer}"/>
                                    <to uri="log:static?exchangeFormatter=#class:com.foo.MyFormatter"/>
                                </route>
                                """.formatted(DYNAMIC_COMMENT)
                        ),
                        //language=yaml
                        yaml(
                                """
                                - route:
                                    from:
                                      uri: "direct:audit"
                                      steps:
                                        - toD:
                                            id: audit
                                            uri: "log:audit?exchangeFormatter=#class:com.foo.MyFormatter&marker=${header.customer}"
                                """,
                                """
                                - route:
                                    from:
                                      uri: "direct:audit"
                                      steps:
                                        - toD:
                                            id: audit
                                            #%1$s
                                            uri: "log:audit?exchangeFormatter=#class:com.foo.MyFormatter&marker=${header.customer}"
                                """.formatted(DYNAMIC_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagWhatsAppWebhookWithoutSecret() {
        rewriteRun(
                mavenProject("test-whatsapp",
                        CamelTestUtil.pomXmlSpec("camel-whatsapp", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class WhatsAppRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("webhook:whatsapp:123456?authorizationToken={{token}}").to("direct:events");
                                        from("webhook:whatsapp:654321?authorizationToken={{token}}&webhookSecret={{secret}}").to("direct:events");
                                        from("webhook:whatsapp:111111?authorizationToken={{token}}&webhookVerification=true").to("direct:events");
                                        from("webhook:whatsapp:222222?authorizationToken={{token}}&webhookVerification=false").to("direct:events");
                                        from("webhook:whatsapp:333333?authorizationToken={{token}}&webhookSecret=").to("direct:events");
                                        from("direct:send").to("whatsapp:123456?authorizationToken={{token}}");
                                    }
                                }
                                """,
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class WhatsAppRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from(/*%1$s*/"webhook:whatsapp:123456?authorizationToken={{token}}").to("direct:events");
                                        from("webhook:whatsapp:654321?authorizationToken={{token}}&webhookSecret={{secret}}").to("direct:events");
                                        from(/*%1$s*/"webhook:whatsapp:111111?authorizationToken={{token}}&webhookVerification=true").to("direct:events");
                                        from("webhook:whatsapp:222222?authorizationToken={{token}}&webhookVerification=false").to("direct:events");
                                        from(/*%1$s*/"webhook:whatsapp:333333?authorizationToken={{token}}&webhookSecret=").to("direct:events");
                                        from("direct:send").to("whatsapp:123456?authorizationToken={{token}}");
                                    }
                                }
                                """.formatted(WHATSAPP_COMMENT)
                        ),
                        //language=yaml
                        yaml(
                                """
                                - route:
                                    from:
                                      uri: "webhook:whatsapp:123456"
                                      parameters:
                                        authorizationToken: "{{token}}"
                                        webhookSecret: "{{secret}}"
                                      steps:
                                        - to:
                                            uri: "direct:events"
                                """
                        ),
                        //language=yaml
                        yaml(
                                """
                                - route:
                                    from:
                                      uri: "webhook:whatsapp:654321"
                                      parameters:
                                        authorizationToken: "{{token}}"
                                      steps:
                                        - log:
                                            message: "remember the webhookSecret=..."
                                """,
                                """
                                - route:
                                    from:
                                      #%1$s
                                      uri: "webhook:whatsapp:654321"
                                      parameters:
                                        authorizationToken: "{{token}}"
                                      steps:
                                        - log:
                                            message: "remember the webhookSecret=..."
                                """.formatted(WHATSAPP_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagWhatsAppWebhookWithoutSecretXml() {
        rewriteRun(
                mavenProject("test-whatsapp-xml",
                        CamelTestUtil.pomXmlSpec("camel-whatsapp", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=xml
                        xml(
                                """
                                <routes xmlns="http://camel.apache.org/schema/spring">
                                    <route>
                                        <from uri="webhook:whatsapp:123456?authorizationToken={{token}}"/>
                                        <to uri="direct:events"/>
                                    </route>
                                    <route>
                                        <from uri="webhook:whatsapp:654321?authorizationToken={{token}}&amp;webhookSecret={{secret}}"/>
                                        <to uri="direct:events"/>
                                    </route>
                                    <route>
                                        <from uri="webhook:whatsapp:222222?authorizationToken={{token}}&amp;webhookVerification=false"/>
                                        <to uri="direct:events"/>
                                    </route>
                                </routes>
                                """,
                                """
                                <routes xmlns="http://camel.apache.org/schema/spring">
                                    <route>
                                        <!--%1$s-->
                                        <from uri="webhook:whatsapp:123456?authorizationToken={{token}}"/>
                                        <to uri="direct:events"/>
                                    </route>
                                    <route>
                                        <from uri="webhook:whatsapp:654321?authorizationToken={{token}}&amp;webhookSecret={{secret}}"/>
                                        <to uri="direct:events"/>
                                    </route>
                                    <route>
                                        <from uri="webhook:whatsapp:222222?authorizationToken={{token}}&amp;webhookVerification=false"/>
                                        <to uri="direct:events"/>
                                    </route>
                                </routes>
                                """.formatted(WHATSAPP_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagOptionsAreValidated() {
        FlagTypeOrMethodUse typed = new FlagTypeOrMethodUse();
        typed.setFullyQualifiedTypeName("org.example.Repository");
        typed.setComment(" CAMEL-12345: review this repository.");
        assertTrue(typed.validate().isValid());

        typed.setComment(" review this repository.");
        assertTrue(typed.validate().isInvalid(), "comment without a JIRA key");

        FlagTypeOrMethodUse method = new FlagTypeOrMethodUse();
        method.setMethodPattern("org.example.Helper#setIn(org.apache.camel.Exchange, java.lang.Object)");
        method.setComment(" CAMEL-12345: review this call.");
        assertTrue(method.validate().isInvalid(), "Type#method pattern");

        FlagTypeOrMethodUse neither = new FlagTypeOrMethodUse();
        neither.setComment(" CAMEL-12345: review this.");
        assertTrue(neither.validate().isInvalid(), "neither a type nor a method");

        FlagEndpointUri uri = new FlagEndpointUri();
        uri.setEips(List.of("toD"));
        uri.setUriPattern("#class:");
        uri.setComment("review this uri");
        assertTrue(uri.validate().isInvalid(), "comment without a JIRA key");
    }

    @Test
    void flagsNeedTheirComponent() {
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-no-flagged-components",
                        CamelTestUtil.pomXmlSpec("camel-core", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class PlainRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:in")
                                            .setHeader("CamelJaxbPartClass", constant("com.example.Order"))
                                            .setHeader("CamelSmppPassword", constant("secret"))
                                            .to("mock:out");
                                    }
                                }
                                """
                        )
                )
        );
    }

    @Test
    void flagCompactYamlAndPrefixedXml() {
        rewriteRun(
                mavenProject("test-compact",
                        CamelTestUtil.pomXmlSpec("camel-jaxb", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=yaml
                        yaml(
                                """
                                - route:
                                    from:
                                      uri: "direct:audit"
                                      steps:
                                        - toD: "log:audit?exchangeFormatter=#class:com.foo.MyFormatter"
                                        - setHeader: {name: CamelJaxbPartClass, constant: com.example.Order}
                                        - toD:
                                            description: "log:a?exchangeFormatter=#class:not.a.Uri"
                                            uri: "log:audit"
                                        - toD:
                                            uri: "log:audit"
                                            parameters:
                                              exchangeFormatter: "#class:com.foo.MyFormatter"
                                """,
                                """
                                - route:
                                    from:
                                      uri: "direct:audit"
                                      steps:
                                        #%1$s
                                        - toD: "log:audit?exchangeFormatter=#class:com.foo.MyFormatter"
                                        #%2$s
                                        - setHeader: {name: CamelJaxbPartClass, constant: com.example.Order}
                                        - toD:
                                            description: "log:a?exchangeFormatter=#class:not.a.Uri"
                                            uri: "log:audit"
                                        - toD:
                                            uri: "log:audit"
                                            parameters:
                                              #%1$s
                                              exchangeFormatter: "#class:com.foo.MyFormatter"
                                """.formatted(DYNAMIC_COMMENT, JAXB_COMMENT)
                        ),
                        //language=xml
                        xml(
                                """
                                <c:routes xmlns:c="http://camel.apache.org/schema/spring">
                                    <c:route>
                                        <c:from uri="direct:audit"/>
                                        <c:toD uri="log:audit?exchangeFormatter=#class:com.foo.MyFormatter"/>
                                    </c:route>
                                </c:routes>
                                """,
                                """
                                <c:routes xmlns:c="http://camel.apache.org/schema/spring">
                                    <c:route>
                                        <c:from uri="direct:audit"/>
                                        <!--%1$s-->
                                        <c:toD uri="log:audit?exchangeFormatter=#class:com.foo.MyFormatter"/>
                                    </c:route>
                                </c:routes>
                                """.formatted(DYNAMIC_COMMENT)
                        )
                )
        );
    }

    @Test
    void flagsAreNotDuplicatedWhenEdited() {
        // a comment with the same JIRA key, even edited by the user, is not added again
        rewriteRun(
                spec -> spec.expectedCyclesThatMakeChanges(CamelTestUtil.isRecipeOverridden() ? 1 : 0),
                mavenProject("test-reviewed",
                        CamelTestUtil.pomXmlSpec("camel-core", CamelTestUtil.CamelVersion.v4_18_5),
                        //language=java
                        java(
                                """
                                import org.apache.camel.builder.RouteBuilder;

                                public class ReviewedRoute extends RouteBuilder {
                                    @Override
                                    public void configure() {
                                        from("direct:audit")
                                            .toD(/* CAMEL-27160: reviewed, MyFormatter is registered */"log:audit?exchangeFormatter=#class:com.foo.MyFormatter");
                                    }
                                }
                                """
                        ),
                        //language=xml
                        xml(
                                """
                                <route xmlns="http://camel.apache.org/schema/spring">
                                    <from uri="direct:audit"/>
                                    <!-- CAMEL-27160: reviewed -->
                                    <!-- the formatter is registered -->
                                    <toD uri="log:audit?exchangeFormatter=#class:com.foo.MyFormatter"/>
                                </route>
                                """
                        )
                )
        );
    }
}
