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

package eu.europa.ec.itb.validation.commons.web.rest.gitb;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Configuration to omit null and empty properties from the JSON of the GITB REST API's model classes.
 * <p>
 * The inclusion rule is applied through a mix-in limited to the GITB model classes, so that the
 * serialisation of all other types is unaffected.
 */
@Configuration
public class GitbJsonConfig {

    /**
     * Mix-in applying the inclusion rule.
     */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    abstract static class NonEmptyMixIn {
    }

    /**
     * The GITB model classes that are serialised by the GITB REST API.
     */
    static final List<Class<?>> MODEL_CLASSES = List.of(
            com.gitb.model.vs.GetModuleDefinitionResponse.class,
            com.gitb.model.vs.ValidateRequest.class,
            com.gitb.model.vs.ValidationModule.class,
            com.gitb.model.vs.ValidationResponse.class,
            com.gitb.model.core.AnyContent.class,
            com.gitb.model.core.Configuration.class,
            com.gitb.model.core.Metadata.class,
            com.gitb.model.core.Parameter.class,
            com.gitb.model.core.TestModule.class,
            com.gitb.model.core.TypedParameter.class,
            com.gitb.model.tr.ReportItem.class,
            com.gitb.model.tr.TAR.class,
            com.gitb.model.tr.TestStepReportType.class,
            com.gitb.model.tr.ValidationCounters.class,
            com.gitb.model.tr.ValidationOverview.class
    );

    /**
     * Customise the application's JSON mapper.
     *
     * @return The customiser.
     */
    @Bean
    public JsonMapperBuilderCustomizer gitbModelJsonMapperCustomizer() {
        return builder -> MODEL_CLASSES.forEach(modelClass -> builder.addMixIn(modelClass, NonEmptyMixIn.class));
    }

}
