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

import com.gitb.vs.GetModuleDefinitionResponse;
import com.gitb.vs.ValidateRequest;
import com.gitb.vs.ValidationResponse;

/**
 * The transport-independent contract of a validator's GITB validation service. It is implemented by each
 * validator's SOAP service implementation and reused by the GITB REST API.
 */
public interface GitbValidationService {

    /**
     * @return The module definition.
     */
    GetModuleDefinitionResponse getModuleDefinition();

    /**
     * Validate the provided input.
     *
     * @param request The request.
     * @param context The transport-level information for the call.
     * @return The response.
     */
    ValidationResponse validate(ValidateRequest request, RequestContext context);

}
