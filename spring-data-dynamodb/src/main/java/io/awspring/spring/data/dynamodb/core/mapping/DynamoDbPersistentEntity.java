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

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.mapping.PersistentEntity;

/**
 * @author Matej Nedic
 * @since 1.0.0
 */
public interface DynamoDbPersistentEntity<T> extends PersistentEntity<T, DynamoDbPersistentProperty> {

	String getTableName();

	IndexKeySchema getKeySchema();

	boolean isSecondaryIndexView();

	@Nullable
	String getIndexName();

	/**
	 * @return the index type of a {@code @SecondaryIndex} view, or {@code null} for any other entity
	 * @since 1.1.0
	 */
	@Nullable
	default IndexType getIndexType() {
		SecondaryIndex annotation = findAnnotation(SecondaryIndex.class);
		return annotation != null ? annotation.type() : null;
	}

	/**
	 * @return the projection of a {@code @SecondaryIndex} view, or {@code null} for any other entity
	 * @since 1.1.0
	 */
	@Nullable
	default IndexProjection getIndexProjection() {
		SecondaryIndex annotation = findAnnotation(SecondaryIndex.class);
		return annotation != null ? annotation.projection() : null;
	}

	/**
	 * @return the non-key attributes an {@link IndexProjection#INCLUDE} view projects, in declaration order; empty for
	 * any other entity or projection
	 * @since 1.1.0
	 */
	default List<String> getIndexNonKeyAttributes() {
		SecondaryIndex annotation = findAnnotation(SecondaryIndex.class);
		return annotation != null ? List.of(annotation.nonKeyAttributes()) : List.of();
	}

	/**
	 * @return the billing mode a {@code @Table} entity declares, or {@code null} when it declares none
	 * ({@link TableBillingMode#UNSET}) or is not a {@code @Table} entity
	 * @since 1.1.0
	 */
	@Nullable
	default TableBillingMode getBillingMode() {
		Table annotation = findAnnotation(Table.class);
		return annotation != null && annotation.billingMode() != TableBillingMode.UNSET ? annotation.billingMode()
				: null;
	}

	/**
	 * Returns the declared provisioned capacity: a {@code @Table} entity's capacity when it is
	 * {@link TableBillingMode#PROVISIONED}, or a {@code @SecondaryIndex} view's own index capacity when it sets one.
	 * @return the provisioned capacity, or {@code null} when none is declared
	 * @since 1.1.0
	 */
	@Nullable
	default ProvisionedCapacity getProvisionedCapacity() {
		Table table = findAnnotation(Table.class);
		if (table != null) {
			return table.billingMode() == TableBillingMode.PROVISIONED
					? new ProvisionedCapacity(table.readCapacityUnits(), table.writeCapacityUnits())
					: null;
		}
		SecondaryIndex index = findAnnotation(SecondaryIndex.class);
		if (index != null && (index.readCapacityUnits() != 0 || index.writeCapacityUnits() != 0)) {
			return new ProvisionedCapacity(index.readCapacityUnits(), index.writeCapacityUnits());
		}
		return null;
	}

	boolean isItemCollectionView();

	@Nullable
	String getItemCollectionPartitionKeyColumn();

	@Nullable
	String getItemCollectionSortKeyColumn();

	@Nullable
	String getItemCollectionIndexName();

	List<VectorIndexMetadata> getVectorIndexes();

	@Nullable
	DynamoDbPersistentProperty getScoreProperty();
}
