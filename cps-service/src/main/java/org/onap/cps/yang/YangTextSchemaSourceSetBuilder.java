/*
 *  ============LICENSE_START=======================================================
 *  Copyright (C) 2020 Pantheon.tech
 *  Modifications Copyright (C) 2022-2026 OpenInfra Foundation Europe.
 *  ================================================================================
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *  SPDX-License-Identifier: Apache-2.0
 *  ============LICENSE_END=========================================================
 */

package org.onap.cps.yang;

import static com.google.common.base.Preconditions.checkNotNull;

import com.google.common.collect.ImmutableMap;
import io.micrometer.core.annotation.Timed;
import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.NoArgsConstructor;
import org.onap.cps.api.exceptions.ModelValidationException;
import org.onap.cps.api.model.ModuleReference;
import org.opendaylight.yangtools.yang.common.Revision;
import org.opendaylight.yangtools.yang.model.api.Module;
import org.opendaylight.yangtools.yang.model.api.SchemaContext;
import org.opendaylight.yangtools.yang.model.api.source.SourceIdentifier;
import org.opendaylight.yangtools.yang.model.api.source.YangTextSource;
import org.opendaylight.yangtools.yang.model.spi.source.StringYangTextSource;
import org.opendaylight.yangtools.yang.parser.api.YangParser;
import org.opendaylight.yangtools.yang.parser.api.YangParserException;
import org.opendaylight.yangtools.yang.parser.api.YangParserFactory;
import org.opendaylight.yangtools.yang.parser.impl.DefaultYangParserFactory;

@NoArgsConstructor
public final class YangTextSchemaSourceSetBuilder {

    private static final Pattern RFC6020_RECOMMENDED_FILENAME_PATTERN =
        Pattern.compile("([\\w-]+)@(\\d{4}-\\d{2}-\\d{2})(?:\\.yang)?", Pattern.CASE_INSENSITIVE);

    private final ImmutableMap.Builder<String, String> yangModelMap = new ImmutableMap.Builder<>();

    // DefaultYangParserFactory is deprecated in YangTools 14.x but no non-deprecated standalone
    // replacement exists. The YangTools team recommends OSGi/Dagger DI which is not applicable here.
    @SuppressWarnings({"deprecation", "removal"})
    private static final YangParserFactory YANG_PARSER_FACTORY =
        new DefaultYangParserFactory();

    /**
     * Add Yang resource context.
     *
     * @param yangResourceNameToContent the resource content
     * @return this builder
     */
    public YangTextSchemaSourceSetBuilder putAll(final Map<String, String> yangResourceNameToContent) {
        this.yangModelMap.putAll(yangResourceNameToContent);
        return this;
    }

    /**
     * Build a YangTextSchemaSourceSet.
     *
     * @return the YangTextSchemaSourceSet
     */
    public YangTextSchemaSourceSet build() {
        final SchemaContext schemaContext = generateSchemaContext(yangModelMap.build());
        return new YangTextSchemaSourceSetImpl(schemaContext);
    }

    /**
     * Add yangResourceNameToContent and build a YangTextSchemaSourceSet.
     *
     * @param yangResourceNameToContent the resource content
     * @return the YangTextSchemaSourceSet
     */
    @Timed(value = "cps.yang.schema.source.set.build", description = "Time taken to build a ODL yang Model")
    public static YangTextSchemaSourceSet of(final Map<String, String> yangResourceNameToContent) {
        return new YangTextSchemaSourceSetBuilder().putAll(yangResourceNameToContent).build();
    }

    /**
     * Validates if SchemaContext can be successfully built from given yang resources.
     *
     * @param yangResourceNameToContent the yang resources as map where key is name and value is content
     * @throws ModelValidationException if validation fails
     */
    public static void validate(final Map<String, String> yangResourceNameToContent) {
        generateSchemaContext(yangResourceNameToContent);
    }

    /**
     * Create a new YangTextSource.
     *
     * @param source           Yang (module) source as string
     * @param sourceIdentifier Identifier of the source
     * @return a YangTextSource created from the given source
     */
    public static YangTextSource getYangTextSource(final String source,
                                                   final SourceIdentifier sourceIdentifier) {
        return new StringYangTextSource(sourceIdentifier, source);
    }

    private record YangTextSchemaSourceSetImpl(SchemaContext schemaContext) implements YangTextSchemaSourceSet {

        @Override
        public List<ModuleReference> getModuleReferences() {
            return schemaContext.getModules().stream().map(YangTextSchemaSourceSetImpl::toModuleReference).toList();
        }

        private static ModuleReference toModuleReference(final Module module) {
            return ModuleReference.builder()
                .moduleName(module.getName())
                .namespace(module.getQNameModule().namespace().toString())
                .revision(module.getRevision().map(Revision::toString).orElse(null))
                .build();
        }
    }

    /**
     * Parse and validate a string representing a yang model to generate a SchemaContext context.
     *
     * @param yangResourceNameToContent is a {@link Map} collection that contains the name of the model represented
     *                                  on yangModelContent as key and the yangModelContent as value.
     * @return the schema context
     */
    private static SchemaContext generateSchemaContext(final Map<String, String> yangResourceNameToContent) {
        final YangParser yangParser = YANG_PARSER_FACTORY.createParser();
        for (final YangTextSource yangTextSource : forResources(yangResourceNameToContent)) {
            final String resourceName = yangTextSource.sourceId().name().getLocalName();
            try {
                yangParser.addSource(yangTextSource);
            } catch (final Exception exception) {
                throw new ModelValidationException("Yang resource processing exception.",
                    String.format("Could not process resource %s:%n%s", resourceName, exception.getMessage()),
                    exception);
            }
        }
        try {
            return yangParser.buildEffectiveModel();
        } catch (final YangParserException yangParserException) {
            final List<String> resourceNames = new ArrayList<>(yangResourceNameToContent.keySet());
            Collections.sort(resourceNames);
            throw new ModelValidationException("Invalid schema set.",
                String.format("Effective schema context build failed for resources %s.", resourceNames),
                yangParserException);
        }
    }

    private static List<YangTextSource> forResources(final Map<String, String> yangResourceNameToContent) {
        return yangResourceNameToContent.entrySet().stream()
            .map(entry -> toYangTextSource(entry.getKey(), entry.getValue())).toList();
    }

    private static YangTextSource toYangTextSource(final String sourceName, final String source) {
        final SourceIdentifier sourceIdentifier =
            createIdentifierFromSourceName(checkNotNull(sourceName));

        return getYangTextSource(source, sourceIdentifier);
    }

    private static SourceIdentifier createIdentifierFromSourceName(final String sourceName) {
        try {
            final Matcher matcher = RFC6020_RECOMMENDED_FILENAME_PATTERN.matcher(sourceName);
            if (matcher.matches()) {
                return new SourceIdentifier(matcher.group(1), Revision.of(matcher.group(2)));
            }
            return new SourceIdentifier(sourceName);
        } catch (final IllegalArgumentException | DateTimeException exception) {
            throw new ModelValidationException("Yang resource processing exception.",
                String.format("Invalid yang resource name '%s': %s", sourceName, exception.getMessage()),
                exception);
        }
    }
}
