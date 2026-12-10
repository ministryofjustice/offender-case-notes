package uk.gov.justice.hmpps.casenotes.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.info.BuildProperties
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient
import uk.gov.justice.hmpps.casenotes.controllers.IntegrationTest

class OpenApiDocsTest(
  @Autowired private val buildProperties: BuildProperties,
) : IntegrationTest() {
  @Test
  fun `open api docs are available`() {
    webTestClient.get()
      .uri("/swagger-ui/index.html?configUrl=/v3/api-docs")
      .accept(MediaType.APPLICATION_JSON)
      .exchange()
      .expectStatus().isOk
  }

  @Test
  fun `open api docs redirect to correct page`() {
    webTestClient.get()
      .uri("/swagger-ui.html")
      .accept(MediaType.APPLICATION_JSON)
      .exchange()
      .expectStatus().is3xxRedirection
      .expectHeader().value("Location") { assertThat(it).isEqualTo("/swagger-ui/index.html") }
  }

  private fun getOpenApiJson(): WebTestClient.BodyContentSpec = webTestClient.get()
    .uri("/v3/api-docs")
    .accept(MediaType.APPLICATION_JSON)
    .exchange()
    .expectStatus().isOk
    .expectBody()

  @Test
  fun `the open api json contains documentation`() {
    getOpenApiJson().jsonPath("paths").isNotEmpty
  }

  @Test
  fun `the swagger json don't contain any duplicate methods`() {
    // Methods in resource classes with the same name end up with operationIds that have _1 and _2 etc. in the name.
    // When the code is then generated from the api docs we refer to the endpoint by operationId. If a new method is
    // added or one removed then the _1 / _2 etc. can change order and thus we end up calling a completely different
    // endpoint next time the code is generated. This test then prevents that from happening by ensuring all endpoints
    // have method names / operation ids.
    getOpenApiJson().jsonPath("*..operationId").value<List<String>> { list ->
      assertThat(list).filteredOn { it.contains("_") }.isEmpty()
    }
  }

  @Test
  fun `the open api json contains the version number`() {
    getOpenApiJson().jsonPath("info.version").isEqualTo(buildProperties.version)
  }

  @Disabled("io.swagger.parser.v3:swagger-parser is temporarily removed because of incompatability")
  @Test
  fun `the open api json is valid`() {
    // val result = OpenAPIV3Parser().readLocation("http://localhost:$port/v3/api-docs", null, null)
    // assertThat(result.messages).isEmpty()
  }

  @Test
  fun `the open api json path security requirements are valid`() {
    val securityRequirements = mutableSetOf<String>()
    getOpenApiJson()
      .jsonPath("security").value<List<Map<String, List<String>>>> { security ->
        securityRequirements.addAll(security.flatMap { it.keys })
        assertThat(securityRequirements).containsExactly("bearer-jwt")
      }
      .jsonPath("components.securitySchemes").value<Map<String, Any>> { securitySchemes ->
        assertThat(securityRequirements).isSubsetOf(securitySchemes.keys)
      }
      .jsonPath("paths.*.*.security").value<List<List<Map<String, Any>>>> { pathSecurity ->
        assertThat(pathSecurity.flatMap { it.flatMap { it.keys } }.toSet()).containsExactly("bearer-jwt")
      }
  }

  @Test
  fun `the security scheme is setup for bearer tokens`() {
    getOpenApiJson()
      .jsonPath("$.components.securitySchemes.bearer-jwt.type").isEqualTo("http")
      .jsonPath("$.components.securitySchemes.bearer-jwt.scheme").isEqualTo("bearer")
      .jsonPath("$.components.securitySchemes.bearer-jwt.bearerFormat").isEqualTo("JWT")
      .jsonPath("$.security[0].bearer-jwt").value<List<String>> {
        assertThat(it).containsAll(listOf("read", "write"))
      }
  }

  @Test
  fun `all endpoints have a security scheme defined`() {
    getOpenApiJson().jsonPath("$.paths[*][*][?(!@.security)]").doesNotExist()
  }

  @Test
  fun `the open api json doesn't include LocalTime`() {
    getOpenApiJson().jsonPath("components.schemas.LocalTime").doesNotExist()
  }
}
