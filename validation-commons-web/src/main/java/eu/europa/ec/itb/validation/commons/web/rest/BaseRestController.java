/*
 * Copyright (C) 2026 European Union
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European Commission - subsequent
 * versions of the EUPL (the "Licence"); You may not use this work except in compliance with the Licence.
 *
 * You may obtain a copy of the Licence at:
 *
 * https://interoperable-europe.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the Licence is distributed on an
 * "AS IS" basis, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the Licence for
 * the specific language governing permissions and limitations under the Licence.
 */

package eu.europa.ec.itb.validation.commons.web.rest;

import com.gitb.tr.TAR;
import eu.europa.ec.itb.validation.commons.BaseFileManager;
import eu.europa.ec.itb.validation.commons.BaseInputHelper;
import eu.europa.ec.itb.validation.commons.FileContent;
import eu.europa.ec.itb.validation.commons.FileInfo;
import eu.europa.ec.itb.validation.commons.LocalisationHelper;
import eu.europa.ec.itb.validation.commons.Utils;
import eu.europa.ec.itb.validation.commons.ValidatorChannel;
import eu.europa.ec.itb.validation.commons.config.ApplicationConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import eu.europa.ec.itb.validation.commons.config.WebDomainConfig;
import eu.europa.ec.itb.validation.commons.error.ValidatorException;
import eu.europa.ec.itb.validation.commons.web.JsonConfig;
import eu.europa.ec.itb.validation.commons.web.errors.NotFoundException;
import eu.europa.ec.itb.validation.commons.web.rest.model.ApiInfo;
import eu.europa.ec.itb.validation.commons.web.rest.model.SchemaInfo;
import eu.europa.ec.itb.validation.commons.web.rest.model.VersionInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.LocaleUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.OutputStream;
import java.util.*;

import static eu.europa.ec.itb.validation.commons.Utils.limitReportItemsIfNeeded;
import static eu.europa.ec.itb.validation.commons.web.Constants.MDC_DOMAIN;

/**
 * Base class used by subclasses realising the validator's REST API controller.
 *
 * @param <T> The domain configuration type.
 * @param <X> The application configuration type.
 * @param <Y> The file manager type.
 * @param <Z> The input helper type.
 */
public abstract class BaseRestController <T extends WebDomainConfig, X extends ApplicationConfig, Y extends BaseFileManager<X>, Z extends BaseInputHelper<X, Y, T>> {

    @Autowired
    protected DomainConfigCache<T> domainConfigs;
    @Autowired
    protected X appConfig;
    @Autowired
    protected Z inputHelper;
    protected ObjectMapper tarObjectMapper = JsonConfig.objectMapper();

    /**
     * Get all domains configured in this validator and their supported validation types.
     *
     * @return A list of domains coupled with their validation types.
     */
    @Operation(summary = "Get API information (all supported domains and validation types).", description="Retrieve the supported domains " +
            "and validation types configured in this validator. These are the domain and validation types that can be used as parameters " +
            "with the API's other operations.")
    @ApiResponse(responseCode = "200", description = "Success", content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, array = @ArraySchema(schema = @Schema(implementation = ApiInfo.class))) })
    @ApiResponse(responseCode = "500", description = "Error (If a problem occurred with processing the request)", content = @Content)
    @GetMapping(value = "/api/info", consumes = MediaType.ALL_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ApiInfo[] infoAll() {
        var listDomainsConfig = domainConfigs.getAllDomainConfigurations().stream().filter(d -> d.isDefined() && d.getChannels().contains(ValidatorChannel.REST_API)).toList();
        ApiInfo[] listApiInfo = new ApiInfo[listDomainsConfig.size()];
        int i=0;
        for (var domainConfig : listDomainsConfig) {
            listApiInfo[i] = ApiInfo.fromDomainConfig(domainConfig);
            i++;
        }
        return listApiInfo;
    }

    /**
     * Get the validation types supported by the current domain.
     *
     * @param domain The domain.
     * @return The list of validation types.
     */
    @Operation(summary = "Get API information (for a given domain).", description = "Retrieve the supported validation types " +
            "that can be requested when calling this API's validation operations.")
    @ApiResponse(responseCode = "200", description = "Success", content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiInfo.class)) })
    @ApiResponse(responseCode = "500", description = "Error (If a problem occurred with processing the request)", content = @Content)
    @ApiResponse(responseCode = "404", description = "Not found (for an invalid domain value)", content = @Content)
    @GetMapping(value = "/{domain}/api/info", consumes = MediaType.ALL_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ApiInfo info(
            @Parameter(required = true, name = "domain", description = "A fixed value corresponding to the specific validation domain.",
                    examples = {
                            @ExampleObject(name="order", summary="Sample 'order' configuration", value="order", description = "The domain value to use for the demo 'order' validator."),
                            @ExampleObject(name="any", summary="Generic 'any' configuration", value = "any", description = "The domain value to use for the generic 'any' validator used to validate content with user-provided validation artefacts.")
                    }
            )
            @PathVariable("domain") String domain
    ) {
        var domainConfig = validateDomain(domain);
        return ApiInfo.fromDomainConfig(domainConfig);
    }

    /**
     * Check if the validator is responding to requests.
     *
     * @param domain The domain.
     * @return A 200 status code.
     */
    @Operation(summary = "Check if the validator is responding to requests.",
            description = "Check if the API for the given domain is available to respond to requests. " +
                    "Can also be used as a general healthcheck, by not specifying a domain." +
                    "This request does not return a body. Only a 200 status code if the healthcheck passes.")
    @ApiResponse(responseCode = "200", description = "Success", content = { @Content(schema = @Schema()) })
    @ApiResponse(responseCode = "500", description = "Error (If a problem occurred with processing the request)", content = @Content)
    @ApiResponse(responseCode = "404", description = "Not found (for an invalid domain value)", content = @Content)
    @AuthExempt
    @GetMapping(value = {"/api/healthcheck", "/{domain}/api/healthcheck"}, consumes = MediaType.ALL_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> healthCheck(
            @Parameter(name = "domain", description = "A fixed value corresponding to the specific validation domain.",
            examples = {
                    @ExampleObject(name="order", summary="Sample 'order' configuration", value="order", description = "The domain value to use for the demo 'order' validator."),
                    @ExampleObject(name="any", summary="Generic 'any' configuration", value = "any", description = "The domain value to use for the generic 'any' validator used to validate content with user-provided validation artefacts.")
            })
            @PathVariable(value = "domain", required = false) String domain
    ) {
        if (domain != null && !domain.isEmpty()) validateDomain(domain);
        return ResponseEntity.ok().build();
    }

    /**
     * Get the validator software version information.
     *
     * @return The version information.
     */
    @Operation(summary = "Return the version of the validator's software.",
            description = "Return the version number and built timestamp for the validator's underlying software.")
    @ApiResponse(responseCode = "200", description = "Success", content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = VersionInfo.class)) })
    @ApiResponse(responseCode = "500", description = "Error (If a problem occurred with processing the request)", content = @Content)
    @GetMapping(value = {"/api/version"}, consumes = MediaType.ALL_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public VersionInfo versionInfo() {
        var versionInfo = new VersionInfo();
        versionInfo.setVersionNumber(appConfig.getVersionNumber());
        versionInfo.setBuildTimestamp(appConfig.getVersionBuildTimestamp());
        return versionInfo;
    }

    /**
     * Validates that the domain exists.
     *
     * @param domain The domain identifier provided in the call.
     * @return The matched domain configuration.
     * @throws NotFoundException If the domain does not exist, or it does not support a REST API.
     */
    protected T validateDomain(String domain) {
        var domainConfig = domainConfigs.getConfigForDomainName(domain);
        if (domainConfig == null || !domainConfig.isDefined() || !domainConfig.getChannels().contains(ValidatorChannel.REST_API)) {
            throw new NotFoundException(domain);
        }
        MDC.put(MDC_DOMAIN, domain);
        return domainConfig;
    }

    /**
     * Determine the locale requested for a validation call and record it so that any error raised while processing the
     * request is reported in that locale (as is the case for the SOAP API). This should be called as early as
     * possible, once the request's domain is known.
     * <p>
     * An unsupported locale results in the domain's default locale, and an invalid locale value is ignored (the
     * resulting error, if any, is reported when the locale is used to produce the report).
     *
     * @param domainConfig The domain configuration.
     * @param requestedLocale The value of the request's "locale" input (can be null).
     * @return The helper to use to localise the request's messages.
     */
    protected LocalisationHelper recordErrorLocaliser(T domainConfig, String requestedLocale) {
        return recordLocaliserFor(domainConfig, requestedLocale);
    }

    /**
     * Static variant of {@link #recordErrorLocaliser(WebDomainConfig, String)}, shared with other REST controllers.
     *
     * @param domainConfig The domain configuration.
     * @param requestedLocale The requested locale (can be null).
     * @return The helper to use to localise the request's messages.
     */
    public static LocalisationHelper recordLocaliserFor(WebDomainConfig domainConfig, String requestedLocale) {
        Locale locale = null;
        try {
            locale = LocaleUtils.toLocale(requestedLocale);
        } catch (IllegalArgumentException e) {
            // Ignore an invalid locale value here.
        }
        var localiser = new LocalisationHelper(domainConfig, Utils.getSupportedLocale(locale, domainConfig));
        BaseErrorHandler.recordLocaliser(localiser);
        return localiser;
    }

    /**
     * Parse, validate and prepare the provided external validation artifacts.
     *
     * @param domainConfig The domain configuration.
     * @param providedSchemas The provided artifacts.
     * @param validationType The validation type.
     * @param artifactType The artifact type (can be null).
     * @param parentFolder The parent folder to use for the validation run.
     * @return The list of artifact files to use.
     */
    protected List<FileInfo> getExternalSchemas(T domainConfig, List<SchemaInfo> providedSchemas, String validationType, String artifactType, File parentFolder) {
        return getExternalSchemas(domainConfig, providedSchemas, "externalSchemas", validationType, artifactType, parentFolder);
    }

    /**
     * Parse, validate and prepare the provided external validation artifacts.
     *
     * @param domainConfig The domain configuration.
     * @param providedSchemas The provided artifacts.
     * @param inputName The name of the request input holding the artifacts (used to identify the faulty artifact in errors, e.g. "externalSchemas[1]").
     * @param validationType The validation type.
     * @param artifactType The artifact type (can be null).
     * @param parentFolder The parent folder to use for the validation run.
     * @return The list of artifact files to use.
     */
    protected List<FileInfo> getExternalSchemas(T domainConfig, List<SchemaInfo> providedSchemas, String inputName, String validationType, String artifactType, File parentFolder) {
        List<SchemaInfo> schemaInfo = Objects.requireNonNullElse(providedSchemas, Collections.emptyList());
        List<FileContent> contents = new ArrayList<>();
        for (int i = 0; i < schemaInfo.size(); i++) {
            var reference = inputName + "[" + i + "]";
            var schema = schemaInfo.get(i);
            var content = ValidatorException.forInput(reference, ValidatorException.MESSAGE_DEFAULT, schema::toFileContent);
            content.setInputReference(reference);
            contents.add(content);
        }
        return inputHelper.validateExternalArtifacts(domainConfig, contents, validationType, artifactType, parentFolder);
    }

    /**
     * The report types accepted by any kind of validator.
     *
     * @return The report mime types.
     */
    protected Set<String> getSupportedReportTypes() {
        return Set.of(MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_XML_VALUE);
    }

    /**
     * Get the first acceptable "Accept" header value from the request, with a default value if no supported
     * value is found.
     *
     * @param request The HTTP request to check.
     * @param defaultValue The default value to consider if no supported value is found.
     * @return The value.
     */
    protected String getAcceptHeader(HttpServletRequest request, String defaultValue) {
        String valueToReturn = null;
        Enumeration<String> headerValues = request.getHeaders(HttpHeaders.ACCEPT);
        while (headerValues.hasMoreElements() && valueToReturn == null) {
            String acceptHeader = headerValues.nextElement();
            for (String acceptableValue: getSupportedReportTypes()) {
                if (acceptHeader.contains(acceptableValue)) {
                    valueToReturn = acceptableValue;
                    break;
                }
            }
        }
        valueToReturn = StringUtils.defaultIfEmpty(valueToReturn, defaultValue);
        if (MediaType.TEXT_XML_VALUE.equals(valueToReturn)) {
            valueToReturn = MediaType.APPLICATION_XML_VALUE;
        }
        return valueToReturn;
    }

    /**
     * Write the TAR report as JSON to the provided output stream.
     *
     * @param outputStream The stream.
     * @param report The report.
     * @param domainConfig THe domain configuration.
     */
    protected void writeReportAsJson(OutputStream outputStream, TAR report, T domainConfig) {
        limitReportItemsIfNeeded(report, domainConfig);
        try {
            tarObjectMapper.writerWithDefaultPrettyPrinter().writeValue(outputStream, report);
        } catch (JacksonException e) {
            throw new IllegalStateException("An error occurred while writing the JSON report.", e);
        }
    }

}
