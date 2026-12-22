/*
 * Copyright 2013-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.awspring.spring.data.dynamodb.core.mapping;

import java.util.Optional;
import org.springframework.data.mapping.context.MappingContext;
import org.springframework.util.Assert;

/**
 * Resolves mapped {@link SecondaryIndex} views by physical table and index name.
 *
 * @author Matej Nedic
 * @since 1.1.0
 */
public final class SecondaryIndexResolver {

	private SecondaryIndexResolver() {
	}

	/**
	 * Finds the view that describes an index. Index names are unique only within a table, so both names participate in
	 * the lookup. An entity that is itself the requested view is returned without scanning the context.
	 * @param mappingContext the mapping context
	 * @param entity the entity used by the current operation
	 * @param tableName physical table name
	 * @param indexName index name
	 * @return a mapped view, or empty when the index is not described by the mapping
	 */
	public static Optional<DynamoDbPersistentEntity<?>> find(
			MappingContext<? extends DynamoDbPersistentEntity<?>, DynamoDbPersistentProperty> mappingContext,
			DynamoDbPersistentEntity<?> entity, String tableName, String indexName) {

		Assert.notNull(mappingContext, "MappingContext must not be null");
		Assert.notNull(entity, "DynamoDbPersistentEntity must not be null");
		Assert.hasText(tableName, "Table name must not be empty");
		Assert.hasText(indexName, "Index name must not be empty");

		if (entity.isSecondaryIndexView() && indexName.equals(entity.getIndexName())
				&& tableName.equals(entity.getTableName())) {
			return Optional.of(entity);
		}

		for (DynamoDbPersistentEntity<?> candidate : mappingContext.getPersistentEntities()) {
			if (!candidate.isSecondaryIndexView() || !indexName.equals(candidate.getIndexName())) {
				continue;
			}
			try {
				if (tableName.equals(candidate.getTableName())) {
					return Optional.of(candidate);
				}
			}
			catch (IllegalStateException unresolvable) {
				// A view without an explicit table can be unrelated to this table in a multi-table mapping context.
			}
		}
		return Optional.empty();
	}
}
