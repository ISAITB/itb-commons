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

package eu.europa.ec.itb.validation.commons.gitb;

import com.gitb.tr.BAR;
import com.gitb.tr.TestAssertionReportType;
import jakarta.xml.bind.JAXBElement;

import javax.xml.datatype.XMLGregorianCalendar;
import java.math.BigInteger;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Converter between the JAXB classes used by the SOAP implementation of the GITB validation service API and the
 * plain model classes used by its REST variant.
 */
public final class GitbModelConverter {

    private GitbModelConverter() { throw new IllegalStateException("Utility class"); }

    /**
     * Convert a REST validation request to its JAXB equivalent.
     *
     * @param request The request (can be null).
     * @return The JAXB request.
     */
    public static com.gitb.vs.ValidateRequest toJaxb(com.gitb.model.vs.ValidateRequest request) {
        var result = new com.gitb.vs.ValidateRequest();
        if (request != null) {
            result.setSessionId(request.getSessionId());
            for (var config : request.getConfig()) {
                var jaxbConfig = new com.gitb.core.Configuration();
                jaxbConfig.setName(config.getName());
                jaxbConfig.setValue(config.getValue());
                result.getConfig().add(jaxbConfig);
            }
            for (var input : request.getInput()) {
                result.getInput().add(toJaxb(input));
            }
        }
        return result;
    }

    /**
     * Convert model content to its JAXB equivalent (recursively).
     *
     * @param content The content.
     * @return The JAXB content.
     */
    public static com.gitb.core.AnyContent toJaxb(com.gitb.model.core.AnyContent content) {
        if (content == null) {
            return null;
        }
        var result = new com.gitb.core.AnyContent();
        result.setName(content.getName());
        result.setValue(content.getValue());
        result.setType(content.getType());
        result.setEncoding(content.getEncoding());
        result.setMimeType(content.getMimeType());
        if (content.getEmbeddingMethod() != null) {
            result.setEmbeddingMethod(com.gitb.core.ValueEmbeddingEnumeration.valueOf(content.getEmbeddingMethod().name()));
        }
        if (content.isForContext() != null) {
            result.setForContext(content.isForContext());
        }
        if (content.isForDisplay() != null) {
            result.setForDisplay(content.isForDisplay());
        }
        for (var item : content.getItem()) {
            result.getItem().add(toJaxb(item));
        }
        return result;
    }

    /**
     * Convert a JAXB validation response to its model equivalent.
     *
     * @param response The response.
     * @return The model response.
     */
    public static com.gitb.model.vs.ValidationResponse toModel(com.gitb.vs.ValidationResponse response) {
        var result = new com.gitb.model.vs.ValidationResponse();
        if (response != null) {
            result.setReport(toModel(response.getReport()));
        }
        return result;
    }

    /**
     * Convert a JAXB report to its model equivalent. The report's items are flattened into a single list
     * with each item's severity level.
     *
     * @param tar The report.
     * @return The model report.
     */
    public static com.gitb.model.tr.TAR toModel(com.gitb.tr.TAR tar) {
        if (tar == null) {
            return null;
        }
        var result = new com.gitb.model.tr.TAR();
        result.setId(tar.getId());
        result.setName(tar.getName());
        if (tar.getResult() != null) {
            result.setResult(com.gitb.model.tr.TestResultType.valueOf(tar.getResult().name()));
        }
        result.setDate(toZonedDateTime(tar.getDate()));
        if (tar.getOverview() != null) {
            var overview = new com.gitb.model.tr.ValidationOverview();
            overview.setProfileID(tar.getOverview().getProfileID());
            overview.setCustomizationID(tar.getOverview().getCustomizationID());
            overview.setTransactionID(tar.getOverview().getTransactionID());
            overview.setValidationServiceName(tar.getOverview().getValidationServiceName());
            overview.setValidationServiceVersion(tar.getOverview().getValidationServiceVersion());
            overview.setNote(tar.getOverview().getNote());
            result.setOverview(overview);
        }
        if (tar.getCounters() != null) {
            var counters = new com.gitb.model.tr.ValidationCounters();
            counters.setNrOfAssertions(toInteger(tar.getCounters().getNrOfAssertions()));
            counters.setNrOfErrors(toInteger(tar.getCounters().getNrOfErrors()));
            counters.setNrOfWarnings(toInteger(tar.getCounters().getNrOfWarnings()));
            result.setCounters(counters);
        }
        result.setContext(toModel(tar.getContext()));
        if (tar.getReports() != null) {
            for (JAXBElement<TestAssertionReportType> element : tar.getReports().getInfoOrWarningOrError()) {
                if (element.getValue() instanceof BAR bar) {
                    result.getItems().add(toModel(bar, element.getName().getLocalPart()));
                }
            }
        }
        return result;
    }

    /**
     * Convert a JAXB report item to its model equivalent.
     *
     * @param bar The item.
     * @param elementName The name of the element wrapping the item (info, warning or error).
     * @return The model item.
     */
    private static com.gitb.model.tr.ReportItem toModel(BAR bar, String elementName) {
        var item = new com.gitb.model.tr.ReportItem();
        item.setAssertionID(bar.getAssertionID());
        item.setDescription(bar.getDescription());
        item.setLocation(bar.getLocation());
        item.setTest(bar.getTest());
        item.setType(bar.getType());
        item.setValue(bar.getValue());
        item.setLevel(switch (elementName) {
            case "error" -> com.gitb.model.tr.SeverityLevel.ERROR;
            case "warning" -> com.gitb.model.tr.SeverityLevel.WARNING;
            default -> com.gitb.model.tr.SeverityLevel.INFO;
        });
        return item;
    }

    /**
     * Convert JAXB content to its model equivalent (recursively).
     *
     * @param content The content.
     * @return The model content.
     */
    public static com.gitb.model.core.AnyContent toModel(com.gitb.core.AnyContent content) {
        if (content == null) {
            return null;
        }
        var result = new com.gitb.model.core.AnyContent();
        result.setName(content.getName());
        result.setValue(content.getValue());
        result.setType(content.getType());
        result.setEncoding(content.getEncoding());
        result.setMimeType(content.getMimeType());
        if (content.getEmbeddingMethod() != null) {
            result.setEmbeddingMethod(com.gitb.model.core.ValueEmbeddingEnumeration.valueOf(content.getEmbeddingMethod().name()));
        }
        if (content.isForContext()) {
            result.setForContext(Boolean.TRUE);
        }
        if (content.isForDisplay()) {
            result.setForDisplay(Boolean.TRUE);
        }
        for (var item : content.getItem()) {
            result.getItem().add(toModel(item));
        }
        return result;
    }

    /**
     * Convert a JAXB module definition response to its model equivalent.
     *
     * @param response The response.
     * @return The model response.
     */
    public static com.gitb.model.vs.GetModuleDefinitionResponse toModel(com.gitb.vs.GetModuleDefinitionResponse response) {
        var result = new com.gitb.model.vs.GetModuleDefinitionResponse();
        if (response != null && response.getModule() != null) {
            var module = response.getModule();
            var modelModule = new com.gitb.model.vs.ValidationModule();
            modelModule.setId(module.getId());
            modelModule.setUri(module.getUri());
            modelModule.setServiceLocation(module.getServiceLocation());
            modelModule.setOperation(module.getOperation());
            if (module.getMetadata() != null) {
                var metadata = new com.gitb.model.core.Metadata();
                metadata.setName(module.getMetadata().getName());
                metadata.setVersion(module.getMetadata().getVersion());
                metadata.setAuthors(module.getMetadata().getAuthors());
                metadata.setDescription(module.getMetadata().getDescription());
                metadata.setPublished(module.getMetadata().getPublished());
                metadata.setLastModified(module.getMetadata().getLastModified());
                modelModule.setMetadata(metadata);
            }
            if (module.getInputs() != null) {
                modelModule.setInputs(module.getInputs().getParam().stream().map(GitbModelConverter::toModel).toList());
            }
            if (module.getOutputs() != null) {
                modelModule.setOutputs(module.getOutputs().getParam().stream().map(GitbModelConverter::toModel).toList());
            }
            if (module.getConfigs() != null) {
                modelModule.setConfigs(module.getConfigs().getParam().stream().map(GitbModelConverter::toModelParameter).toList());
            }
            result.setModule(modelModule);
        }
        return result;
    }

    private static com.gitb.model.core.TypedParameter toModel(com.gitb.core.TypedParameter parameter) {
        var result = new com.gitb.model.core.TypedParameter();
        copyParameter(parameter, result);
        result.setType(parameter.getType());
        result.setEncoding(parameter.getEncoding());
        return result;
    }

    private static com.gitb.model.core.Parameter toModelParameter(com.gitb.core.Parameter parameter) {
        var result = new com.gitb.model.core.Parameter();
        copyParameter(parameter, result);
        return result;
    }

    private static void copyParameter(com.gitb.core.Parameter source, com.gitb.model.core.Parameter target) {
        target.setName(source.getName());
        target.setValue(source.getValue());
        target.setLabel(source.getLabel());
        target.setDesc(source.getDesc());
        if (source.getUse() != null) {
            target.setUse(com.gitb.model.core.UsageEnumeration.valueOf(source.getUse().name()));
        }
        if (source.getKind() != null) {
            target.setKind(com.gitb.model.core.ConfigurationType.valueOf(source.getKind().name()));
        }
    }

    private static ZonedDateTime toZonedDateTime(XMLGregorianCalendar date) {
        return date == null ? null : date.toGregorianCalendar().toZonedDateTime().withZoneSameInstant(ZoneId.systemDefault());
    }

    private static Integer toInteger(BigInteger value) {
        return value == null ? null : value.intValue();
    }

}
