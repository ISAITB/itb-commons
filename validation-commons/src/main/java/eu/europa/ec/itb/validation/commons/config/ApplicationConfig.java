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

package eu.europa.ec.itb.validation.commons.config;

import eu.europa.ec.itb.validation.commons.RateLimitPolicy;
import eu.europa.ec.itb.validation.commons.error.ValidatorException;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.util.unit.DataSize;

import java.io.File;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Common application-level configuration properties shared by all validators.
 */
public abstract class ApplicationConfig {

    private static final Logger logger = LoggerFactory.getLogger(ApplicationConfig.class);
    public static final String RATE_LIMIT_ENABLED_PROPERTY = "validator.rateLimit.enabled";

    @Autowired
    private Environment env = null;

    private String resourceRoot;
    private String tmpFolder;
    private Set<String> domain;
    private final Map<String, String> domainIdToDomainName = new HashMap<>();
    private final Map<String, String> domainNameToDomainId = new HashMap<>();
    private String startupTimestamp;
    private String resourceUpdateTimestamp;
    private long cleanupWebRate = 300000L;
    private boolean restrictResourcesToDomain = Boolean.TRUE;
    private final RateLimit rateLimit = new RateLimit();
    private final RemoteLimits remoteLimits = new RemoteLimits();
    private final Webhook webhook = new Webhook();
    private final Auth auth = new Auth();
    private String identifier;
    private boolean supportsTestDefinitionInReportItems;
    private boolean supportsAdditionalInformationInReportItems;
    private String baseSoapEndpointUrl;
    private boolean allowUriInputs = false;
    private Set<String> allowedUriInputs;
    private List<NormalizedURI> normalizedAllowedUriInputs;
    private Set<String> allowedUriImports;
    private List<NormalizedURI> normalizedAllowedUriImports;

    /**
     * Get the build version of the validator.
     *
     * @return The build version.
     */
    public String getVersionNumber() {
        return env.getProperty("validator.buildVersion");
    }

    /**
     * Get the built timestamp for the validator.
     *
     * @return The timestamp.
     */
    public String getVersionBuildTimestamp() {
        return env.getProperty("validator.buildTimestamp");
    }

    /**
     * Parse the normalized URIs
     *
     * @param allowedUris The URIs to process.
     * @return The normalized URIs.
     */
    private List<NormalizedURI> parseNormalizedUris(Set<String> allowedUris) {
        return allowedUris.stream()
                .map(input -> {
                    try {
                        var uri = new URI(input);
                        if (uri.isAbsolute()) {
                            return NormalizedURI.of(uri);
                        } else {
                            logger.warn("Allowed base URI [{}] was not absolute and will be skipped.", input);
                            return null;
                        }
                    } catch (URISyntaxException e) {
                        logger.warn("Allowed base URI [{}] was not a valid URI and will be skipped.", input, e);
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * @return The normalized allowed URI inputs for consistent comparisons.
     */
    public List<NormalizedURI> getNormalizedAllowedUriInputs() {
        if (normalizedAllowedUriInputs == null) {
            normalizedAllowedUriInputs = parseNormalizedUris(getAllowedUriInputs());
            if (normalizedAllowedUriInputs.isEmpty() && allowUriInputs) {
                logger.warn("URI inputs are configured as enabled but no allowed base URIs have been defined. URI inputs will be disabled.");
                allowUriInputs = false;
            }
        }
        return normalizedAllowedUriInputs;
    }

    /**
     * @return The normalized allowed URI inputs for consistent comparisons.
     */
    public List<NormalizedURI> getNormalizedAllowedUriImports() {
        if (normalizedAllowedUriImports == null) {
            normalizedAllowedUriImports = parseNormalizedUris(getAllowedUriImports());
        }
        return normalizedAllowedUriImports;
    }

    /**
     * @return The allowed input URI prefixes (treated as a whitelist).
     */
    public Set<String> getAllowedUriInputs() {
        return Objects.requireNonNullElseGet(allowedUriInputs, Collections::emptySet);
    }

    /**
     * @param allowedUriInputs The allowed input URI prefixes (treated as a whitelist).
     */
    public void setAllowedUriInputs(Set<String> allowedUriInputs) {
        this.allowedUriInputs = allowedUriInputs;
    }

    /**
     * @return The allowed imported URI prefixes (treated as a whitelist).
     */
    public Set<String> getAllowedUriImports() {
        return Objects.requireNonNullElseGet(allowedUriImports, Collections::emptySet);
    }

    /**
     * @param allowedUriImports The allowed imported URI prefixes (treated as a whitelist).
     */
    public void setAllowedUriImports(Set<String> allowedUriImports) {
        this.allowedUriImports = allowedUriImports;
    }

    /**
     * @return Whether or not URI external inputs are allowed.
     */
    public boolean isAllowUriInputs() {
        return allowUriInputs;
    }

    /**
     * @param allowUriInputs Whether or not URI external inputs are allowed.
     */
    public void setAllowUriInputs(boolean allowUriInputs) {
        this.allowUriInputs = allowUriInputs;
    }

    /**
     * @return The base public URL for the validator's SOAP endpoints (up to, and without including, the domain).
     */
    public String getBaseSoapEndpointUrl() {
        return baseSoapEndpointUrl;
    }

    /**
     * @param baseSoapEndpointUrl The base public URL for the validator's SOAP endpoints (up to, and without including, the domain).
     */
    public void setBaseSoapEndpointUrl(String baseSoapEndpointUrl) {
        this.baseSoapEndpointUrl = baseSoapEndpointUrl;
    }

    /**
     * @return True if test definitions are supported in validation report items.
     */
    public boolean isSupportsTestDefinitionInReportItems() {
        return supportsTestDefinitionInReportItems;
    }

    /**
     * @param supportsTestDefinitionInReportItems True if test definitions are supported in validation report items.
     */
    public void setSupportsTestDefinitionInReportItems(boolean supportsTestDefinitionInReportItems) {
        this.supportsTestDefinitionInReportItems = supportsTestDefinitionInReportItems;
    }

    /**
     * @return True if additional information is supported in validation report items.
     */
    public boolean isSupportsAdditionalInformationInReportItems() {
        return supportsAdditionalInformationInReportItems;
    }

    /**
     * @param supportsAdditionalInformationInReportItems True if additional information is supported in validation report items.
     */
    public void setSupportsAdditionalInformationInReportItems(boolean supportsAdditionalInformationInReportItems) {
        this.supportsAdditionalInformationInReportItems = supportsAdditionalInformationInReportItems;
    }

    /**
     * @return The rate (in milliseconds) at which temporary web resources are cleaned up.
     */
    public long getCleanupWebRate() {
        return cleanupWebRate;
    }

    /**
     * @param cleanupWebRate The rate (in milliseconds) at which temporary web resources are cleaned up.
     */
    public void setCleanupWebRate(long cleanupWebRate) {
        this.cleanupWebRate = cleanupWebRate;
    }

    /**
     * @return The complete filesystem path from which domain folders are to be loaded.
     */
    public String getResourceRoot() {
        return resourceRoot;
    }

    /**
     * @param resourceRoot The complete filesystem path from which domain folders are to be loaded.
     */
    public void setResourceRoot(String resourceRoot) {
        this.resourceRoot = resourceRoot;
    }

    /**
     * @return The complete file system path for the validator's temporary work folder.
     */
    public String getTmpFolder() {
        return tmpFolder;
    }

    /**
     * @param tmpFolder The complete file system path for the validator's temporary work folder.
     */
    public void setTmpFolder(String tmpFolder) {
        this.tmpFolder = tmpFolder;
    }

    /**
     * Get the folder in which the web server stores the parts of uploaded multipart requests (removed by the web server
     * at the end of each request).
     * <p>
     * The folder is returned as an absolute path. This is important because the web server interprets a relative path
     * as relative to its own work folder, which is located in the OS temp folder. A path such as "/validator/tmp" is for
     * example not absolute on Windows (it has no drive), even though it is resolved against the current drive by Java.
     *
     * @return The folder, a sub-folder beneath the validator's temporary work folder.
     */
    public File getMultipartTmpFolder() {
        return new File(getTmpFolder(), "multipart").getAbsoluteFile();
    }

    /**
     * @return A set of folder names under the resource root from which domain configurations will be loaded.
     */
    public Set<String> getDomain() {
        return domain;
    }

    /**
     * @param domain A set of folder names under the resource root from which domain configurations will be loaded.
     */
    public void setDomain(Set<String> domain) {
        this.domain = domain;
    }

    /**
     * @return The map mapping domain identifiers (folder names) to public domain names.
     */
    public Map<String, String> getDomainIdToDomainName() {
        return domainIdToDomainName;
    }

    /**
     * @return The map mapping public domain names to domain identifiers (folder names).
     */
    public Map<String, String> getDomainNameToDomainId() {
        return domainNameToDomainId;
    }

    /**
     * @return The validator's startup timestamp.
     */
    public String getStartupTimestamp() {
        return startupTimestamp;
    }

    /**
     * @return The timestamp for the validation resources' last modification.
     */
    public String getResourceUpdateTimestamp() {
        return resourceUpdateTimestamp;
    }

    /**
     * @param restrictResourcesToDomain True if a domain's files are loaded strictly from within the domain's folder.
     */
    public void setRestrictResourcesToDomain(boolean restrictResourcesToDomain) {
    	this.restrictResourcesToDomain = restrictResourcesToDomain;
    }

    /**
     * @return True if a domain's files are loaded strictly from within the domain's folder.
     */
    public boolean isRestrictResourcesToDomain() {
    	return this.restrictResourcesToDomain;
    }

    /**
     * @return Configuration for validation rate limiting.
     */
    public RateLimit getRateLimit() {
        return rateLimit;
    }

    /**
     * @return Configuration for the limits applied to remote resources loaded during a validation.
     */
    public RemoteLimits getRemoteLimits() {
        return remoteLimits;
    }

    /**
     * @return Configuration on the statistics collection webhook.
     */
    public Webhook getWebhook() {
    	return this.webhook;
    }

    /**
     * @return Default configuration for the authentication of calls to the GITB APIs (overridable per domain).
     */
    public Auth getAuth() {
        return auth;
    }

    /**
     * @return An identifier for the validator application instance.
     */
    public String getIdentifier() {
    	return this.identifier;
    }

    /**
     * @param identifier An identifier for the validator application instance.
     */
    public void setIdentifier(String identifier) {
    	this.identifier = identifier;
    }

    /**
     * Check to see if the provided URI is allowed to be loaded.
     * <p>
     * Externally provided URIs must be generally allowed, but also the provided
     * URI must match one of the whitelisted URI prefixes.
     *
     * @param uri The URI to check.
     * @return Whether reading is allowed (always true otherwise an exception is raised).
     * @throws ValidatorException If reading the provided URI is not allowed.
     */
    public boolean isUriReadAllowed(String uri) {
        boolean allowed = false;
        if (isAllowUriInputs()) {
            NormalizedURI normalizedUri;
            try {
                normalizedUri = NormalizedURI.of(URI.create(uri));
            } catch (IllegalArgumentException e) {
                throw new ValidatorException("validator.label.exception.unableToProcessURI", e);
            }
            allowed = getNormalizedAllowedUriInputs().stream()
                    .anyMatch(whitelistedUri -> whitelistedUri.isPrefixOf(normalizedUri));
        }
        if (!allowed) throw new ValidatorException("validator.label.exception.notAllowedToReadUri");
        return true;
    }

    /**
     * Initialisation method to be called when creating subclasses of this class.
     */
    protected void init() {
        if (resourceRoot != null) {
            if (!Files.isDirectory(Paths.get(resourceRoot))) {
                throw new IllegalStateException("When provided, the validator.resourceRoot property must point to an existing directory");
            }
            // Setup domain.
            if (domain == null || domain.isEmpty()) {
                File[] directories = new File(resourceRoot).listFiles(File::isDirectory);
                if (directories == null || directories.length == 0) {
                    throw new IllegalStateException("The resource root directory ["+resourceRoot+"] is empty");
                }
                domain = Arrays.stream(directories).map(File::getName).collect(Collectors.toSet());
            }
        } else {
            try {
                File tempFolder = Files.createTempDirectory("temp").toFile();
                Runtime.getRuntime().addShutdownHook(new Thread(() -> FileUtils.deleteQuietly(tempFolder)));
                try (var in = Thread.currentThread()
                        .getContextClassLoader()
                        .getResourceAsStream(getGenericConfigPath())) {
                    FileUtils.copyInputStreamToFile(Objects.requireNonNull(in), Path.of(tempFolder.getAbsolutePath(), "any", "config.properties").toFile());
                }
                System.setProperty("validator.resourceRoot", tempFolder.toPath().toAbsolutePath().toString());
                File[] directories = new File(tempFolder.getAbsolutePath()).listFiles(File::isDirectory);
                if (directories == null || directories.length == 0) {
                    throw new IllegalStateException("The resource root directory ["+tempFolder+"] is empty");
                }
                domain = Arrays.stream(directories).map(File::getName).collect(Collectors.toSet());
                resourceRoot = tempFolder.getAbsolutePath();
            } catch (java.io.IOException e){
                throw new IllegalStateException("The validator.resourceRoot property was not set and an error prevented using the validator's generic 'any' configuration", e);
            }
        }
        logger.info("Loaded validation domains: {}", domain);
        StringBuilder logMsg = new StringBuilder();
        for (String domainFolder: domain) {
            String domainName = StringUtils.defaultIfBlank(env.getProperty("validator.domainName."+domainFolder), domainFolder);
            this.domainIdToDomainName.put(domainFolder, domainName);
            this.domainNameToDomainId.put(domainName, domainFolder);
            logMsg.append('[').append(domainFolder).append("]=[").append(domainName).append("]");
        }
        logger.info("Loaded validation domain names: {}", logMsg);
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss (XXX)");
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss (XXX)");
        startupTimestamp = dtf.format(ZonedDateTime.now());
        resourceUpdateTimestamp = sdf.format(new Date(Paths.get(resourceRoot).toFile().lastModified()));
        // Load URI input and import configuration
        getNormalizedAllowedUriInputs();
        getNormalizedAllowedUriImports();
    }

    /**
     * Returns a generic configuration path. This is expected to overriden by individual validator implementations
     * depending on the location of their generic configuration in the classpath.
     *
     * @return The configuration path on the classpath.
     */
    protected String getGenericConfigPath() {
        return "any/config.properties";
    }

    /**
     * Class to hold the limits applied to the remote resources loaded during a validation.
     * <p>
     * These apply per application instance (not per domain) and are configured via the {@code validator.remoteLimits.*}
     * properties (e.g. {@code validator.remoteLimits.maxResourceSize=50MB}).
     */
    public static class RemoteLimits {

        private DataSize maxResourceSize = DataSize.ofMegabytes(50);
        private int maxRequests = 200;
        private DataSize maxTotalSize = DataSize.ofMegabytes(250);
        private long requestTimeout = 60000L;
        private DataSize cacheMaxSize = DataSize.ofMegabytes(500);

        /**
         * @return The maximum size of a single remote resource.
         */
        public DataSize getMaxResourceSize() {
            return maxResourceSize;
        }

        /**
         * @param maxResourceSize The maximum size of a single remote resource.
         */
        public void setMaxResourceSize(DataSize maxResourceSize) {
            this.maxResourceSize = maxResourceSize;
        }

        /**
         * @return The maximum number of remote requests (including redirects) allowed for a single validation.
         */
        public int getMaxRequests() {
            return maxRequests;
        }

        /**
         * @param maxRequests The maximum number of remote requests (including redirects) allowed for a single validation.
         */
        public void setMaxRequests(int maxRequests) {
            this.maxRequests = maxRequests;
        }

        /**
         * @return The maximum total size of all remote resources loaded for a single validation.
         */
        public DataSize getMaxTotalSize() {
            return maxTotalSize;
        }

        /**
         * @param maxTotalSize The maximum total size of all remote resources loaded for a single validation.
         */
        public void setMaxTotalSize(DataSize maxTotalSize) {
            this.maxTotalSize = maxTotalSize;
        }

        /**
         * @return The maximum time (in milliseconds) allowed for a single remote request, including the reading of its response.
         */
        public long getRequestTimeout() {
            return requestTimeout;
        }

        /**
         * @param requestTimeout The maximum time (in milliseconds) allowed for a single remote request, including the reading of its response.
         */
        public void setRequestTimeout(long requestTimeout) {
            this.requestTimeout = requestTimeout;
        }

        /**
         * @return The maximum total size of the remote resources kept in the validator's local cache.
         */
        public DataSize getCacheMaxSize() {
            return cacheMaxSize;
        }

        /**
         * @param cacheMaxSize The maximum total size of the remote resources, imported by user-provided artefacts, kept in the validator's local cache.
         */
        public void setCacheMaxSize(DataSize cacheMaxSize) {
            this.cacheMaxSize = cacheMaxSize;
        }
    }

    /**
     * Class to hold the validation rate limiting configuration.
     */
    public static class RateLimit {

        private boolean enabled;
        private Map<RateLimitPolicy, Long> capacity;
        private boolean warnOnly;
        private String ipHeader;

        /**
         * @return Whether rate limiting is enabled.
         */
        public boolean isEnabled() {
            return enabled;
        }

        /**
         * @param enabled Whether rate limiting is enabled.
         */
        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        /**
         * @return The rate capacities per type of endpoint (policy).
         */
        public Map<RateLimitPolicy, Long> getCapacity() {
            return capacity;
        }

        /**
         * @param capacity The rate capacities per type of endpoint (policy).
         */
        public void setCapacity(Map<RateLimitPolicy, Long> capacity) {
            this.capacity = capacity;
        }

        /**
         * @return Whether hitting the rate limit results only in a warning as opposed to blocking the request.
         */
        public boolean isWarnOnly() {
            return warnOnly;
        }

        /**
         * @param warnOnly Whether hitting the rate limit results only in a warning as opposed to blocking the request.
         */
        public void setWarnOnly(boolean warnOnly) {
            this.warnOnly = warnOnly;
        }

        /**
         * @return The name of an HTTP header to read the client's IP address from.
         */
        public String getIpHeader() {
            return ipHeader;
        }

        /**
         * @param ipHeader The name of an HTTP header to read the client's IP address from.
         */
        public void setIpHeader(String ipHeader) {
            this.ipHeader = ipHeader;
        }
    }

    /**
     * Class to hold the default (application-level) authentication requirements for the GITB APIs.
     * <p>
     * Configured via the {@code validator.auth.*} properties and overridable per domain.
     */
    public static class Auth {

        private final HttpAuthProperties rest = new HttpAuthProperties();
        private final HttpAuthProperties gitbRest = new HttpAuthProperties();
        private final Soap soap = new Soap();

        /**
         * @return Requirements for the validator's own REST API.
         */
        public HttpAuthProperties getRest() {
            return rest;
        }

        /**
         * @return Requirements for the GITB REST API.
         */
        public HttpAuthProperties getGitbRest() {
            return gitbRest;
        }

        /**
         * @return Requirements for the GITB SOAP API.
         */
        public Soap getSoap() {
            return soap;
        }

        /**
         * Authentication properties for a REST-style API (the validator's own REST API or the GITB REST API).
         */
        public static class HttpAuthProperties {

            private String apiKey;
            private String apiKeyHeader = AuthConfig.DEFAULT_API_KEY_HEADER;
            private String basicUsername;
            private String basicPassword;

            /** @return The expected API key. */
            public String getApiKey() { return apiKey; }
            /** @param apiKey The expected API key. */
            public void setApiKey(String apiKey) { this.apiKey = apiKey; }
            /** @return The name of the header carrying the API key. */
            public String getApiKeyHeader() { return apiKeyHeader; }
            /** @param apiKeyHeader The name of the header carrying the API key. */
            public void setApiKeyHeader(String apiKeyHeader) { this.apiKeyHeader = apiKeyHeader; }
            /** @return The expected HTTP Basic username. */
            public String getBasicUsername() { return basicUsername; }
            /** @param basicUsername The expected HTTP Basic username. */
            public void setBasicUsername(String basicUsername) { this.basicUsername = basicUsername; }
            /** @return The expected HTTP Basic password. */
            public String getBasicPassword() { return basicPassword; }
            /** @param basicPassword The expected HTTP Basic password. */
            public void setBasicPassword(String basicPassword) { this.basicPassword = basicPassword; }
        }

        /**
         * Authentication properties for the GITB SOAP API.
         */
        public static class Soap {

            private String basicUsername;
            private String basicPassword;
            private String tokenUsername;
            private String tokenPassword;
            private String tokenPasswordType;
            private long tokenMaxAge = AuthConfig.DEFAULT_TOKEN_MAX_AGE.toSeconds();

            /** @return The expected HTTP Basic username. */
            public String getBasicUsername() { return basicUsername; }
            /** @param basicUsername The expected HTTP Basic username. */
            public void setBasicUsername(String basicUsername) { this.basicUsername = basicUsername; }
            /** @return The expected HTTP Basic password. */
            public String getBasicPassword() { return basicPassword; }
            /** @param basicPassword The expected HTTP Basic password. */
            public void setBasicPassword(String basicPassword) { this.basicPassword = basicPassword; }
            /** @return The expected UsernameToken username. */
            public String getTokenUsername() { return tokenUsername; }
            /** @param tokenUsername The expected UsernameToken username. */
            public void setTokenUsername(String tokenUsername) { this.tokenUsername = tokenUsername; }
            /** @return The expected UsernameToken password. */
            public String getTokenPassword() { return tokenPassword; }
            /** @param tokenPassword The expected UsernameToken password. */
            public void setTokenPassword(String tokenPassword) { this.tokenPassword = tokenPassword; }
            /** @return How UsernameToken passwords must be provided ("digest" or "text"). */
            public String getTokenPasswordType() { return tokenPasswordType; }
            /** @param tokenPasswordType How UsernameToken passwords must be provided ("digest" or "text"). */
            public void setTokenPasswordType(String tokenPasswordType) { this.tokenPasswordType = tokenPasswordType; }
            /** @return The tolerated token age (and clock skew) in seconds. */
            public long getTokenMaxAge() { return tokenMaxAge; }
            /** @param tokenMaxAge The tolerated token age (and clock skew) in seconds. */
            public void setTokenMaxAge(long tokenMaxAge) { this.tokenMaxAge = tokenMaxAge; }
        }
    }

    /**
     * Private class for the webhook config properties.
     */
    public static class Webhook {
    	
    	private String statistics;
    	
    	private String statisticsSecret;

        private boolean statisticsEnableCountryDetection;

        private String statisticsCountryDetectionDbFile;

        private String ipHeader;

        /**
         * @param statistics The webhook URL.
         */
    	public void setStatistics(String statistics) {
    		this.statistics = statistics;
    	}

        /**
         * @return The webhook URL.
         */
    	public String getStatistics() {
    		return this.statistics;
    	}

        /**
         * @param statisticsSecret The secret to be passed as a URL parameter on the webhook calls.
         */
    	public void setStatisticsSecret(String statisticsSecret) {
    		this.statisticsSecret = statisticsSecret;
    	}

        /**
         * @return The secret to be passed as a URL parameter on the webhook calls.
         */
    	public String getStatisticsSecret() {
    		return this.statisticsSecret;
    	}

        /**
         * @param statisticsEnableCountryDetection True if the country code should be extracted form the client's IP
         *                                         address and included in the webhook call payload.
         */
        public void setStatisticsEnableCountryDetection(boolean statisticsEnableCountryDetection){
            this.statisticsEnableCountryDetection = statisticsEnableCountryDetection;
        }

        /**
         * @return True if the country code should be extracted form the client's IP address and included in the webhook
         * call payload.
         */
        public boolean isStatisticsEnableCountryDetection(){
            return this.statisticsEnableCountryDetection;
        }

        /**
         * @param statisticsCountryDetectionDbFile The complete filesystem path to load the MaxMind DB file from from country code
         *                                         extraction.
         */
        public void setStatisticsCountryDetectionDbFile(String statisticsCountryDetectionDbFile){
            this.statisticsCountryDetectionDbFile = statisticsCountryDetectionDbFile;
        }

        /**
         * @return The complete filesystem path to load the MaxMind DB file from from country code extraction.
         */
        public String getStatisticsCountryDetectionDbFile(){
            return this.statisticsCountryDetectionDbFile;
        }

        /**
         * @return The HTTP header to first consult when retrieving the client's IP address.
         */
        public String getIpHeader(){
            return this.ipHeader;
        }

        /**
         * @param ipHeader The HTTP header to first consult when retrieving the client's IP address.
         */
        public void setIpHeader(String ipHeader){
            this.ipHeader = ipHeader;
        }
    }
    
}
