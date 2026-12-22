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
package io.awspring.spring.data.dynamodb.core;

import io.awspring.spring.data.dynamodb.core.converter.DynamoDbConverter;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbPersistentEntity;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbPersistentProperty;
import io.awspring.spring.data.dynamodb.core.mapping.IndexKeySchema;
import io.awspring.spring.data.dynamodb.core.mapping.IndexProjection;
import io.awspring.spring.data.dynamodb.core.mapping.IndexType;
import io.awspring.spring.data.dynamodb.core.mapping.KeyTemplateResolver;
import io.awspring.spring.data.dynamodb.core.mapping.ProvisionedCapacity;
import java.net.URL;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.mapping.MappingException;
import org.springframework.util.Assert;
import org.springframework.util.ClassUtils;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndex;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.LocalSecondaryIndex;
import software.amazon.awssdk.services.dynamodb.model.Projection;
import software.amazon.awssdk.services.dynamodb.model.ProjectionType;
import software.amazon.awssdk.services.dynamodb.model.ProvisionedThroughput;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

/**
 * Derives DynamoDB table schemas from mapped entities.
 * <p>
 * The base table key schema comes from the {@code @PartitionKey} and {@code @SortKey} (or base-table
 * {@code @SortKeyTemplate}) of a {@code @Table} entity. Every {@code @SecondaryIndex} view registered in the mapping
 * context that targets the same physical table becomes a secondary index with the view's
 * {@link io.awspring.spring.data.dynamodb.core.mapping.SecondaryIndex#projection() projection} ({@code ALL} by
 * default): a global secondary index for {@link IndexType#GLOBAL} views and a local secondary index for
 * {@link IndexType#LOCAL} views. Multi-attribute GSI keys are derived from the {@code order} of repeated key
 * annotations. The capacity mode comes from {@code @Table(billingMode)}: {@link BillingMode#PROVISIONED} with the
 * declared capacity units, which each global secondary index uses unless its view declares its own, or
 * {@link BillingMode#PAY_PER_REQUEST} when no {@code @Table} entity on the table declares a mode.
 * <p>
 * Vector indexes, streams, TTL, and tags cannot be derived from the mapping. Callers customize the returned
 * {@link CreateTableRequest.Builder} for those.
 *
 * @author Matej Nedic
 * @since 1.1.0
 */
public class DynamoDbSchemaFactory {

	private final DynamoDbConverter converter;

	/**
	 * Creates a schema factory.
	 * @param converter converter whose mapping context and custom conversions describe the entities
	 */
	public DynamoDbSchemaFactory(DynamoDbConverter converter) {
		Assert.notNull(converter, "DynamoDbConverter must not be null");
		this.converter = converter;
	}

	/**
	 * Builds a {@code CreateTable} request for the entity's resolved table name.
	 * @param entityClass a {@code @Table} entity class
	 * @return a builder that callers may customize before building
	 */
	public CreateTableRequest.Builder getCreateTableRequestFor(Class<?> entityClass) {
		DynamoDbPersistentEntity<?> entity = getRequiredPersistentEntity(entityClass);
		return getCreateTableRequestFor(entity, entity.getTableName());
	}

	/**
	 * Builds a {@code CreateTable} request including every {@code @SecondaryIndex} view mapped to {@code tableName}.
	 * @param entity a {@code @Table} entity
	 * @param tableName physical table name
	 * @return a builder that callers may customize before building
	 */
	public CreateTableRequest.Builder getCreateTableRequestFor(DynamoDbPersistentEntity<?> entity, String tableName) {
		return getCreateTableRequestFor(entity, tableName, getSecondaryIndexViewsFor(tableName));
	}

	/**
	 * Builds a {@code CreateTable} request with an explicit set of index views.
	 * @param entity a {@code @Table} entity
	 * @param tableName physical table name
	 * @param indexViews {@code @SecondaryIndex} views to create as global or local secondary indexes
	 * @return a builder that callers may customize before building
	 */
	public CreateTableRequest.Builder getCreateTableRequestFor(DynamoDbPersistentEntity<?> entity, String tableName,
			Collection<? extends DynamoDbPersistentEntity<?>> indexViews) {

		Assert.notNull(entity, "Entity must not be null");
		Assert.hasText(tableName, "Table name must not be empty");
		Assert.notNull(indexViews, "Index views must not be null");

		if (entity.isSecondaryIndexView() || entity.isItemCollectionView()) {
			throw new MappingException(String.format(
					"%s is a read-only view; create the table from the @Table entity that owns the base key schema",
					entity.getType().getName()));
		}

		Map<String, ScalarAttributeType> attributeTypes = new LinkedHashMap<>();
		List<KeySchemaElement> tableKeySchema = getTableKeySchema(entity, attributeTypes);
		ProvisionedCapacity tableCapacity = getTableCapacity(entity, tableName);

		Map<String, IndexDefinition> indexes = new LinkedHashMap<>();
		Map<String, ProvisionedCapacity> indexCapacities = new LinkedHashMap<>();
		for (DynamoDbPersistentEntity<?> view : indexViews) {
			IndexDefinition index = getIndexDefinition(view, entity, tableKeySchema, attributeTypes);
			IndexDefinition existing = indexes.putIfAbsent(index.name(), index);
			if (existing != null && !existing.equals(index)) {
				throw new MappingException(String.format(
						"Index '%s' on table '%s' is mapped by more than one @SecondaryIndex view with different "
								+ "definitions: %s and %s",
						index.name(), tableName, existing, index));
			}
			collectIndexCapacity(view, index.name(), tableName, tableCapacity, indexCapacities);
		}

		List<AttributeDefinition> attributeDefinitions = new ArrayList<>(attributeTypes.size());
		attributeTypes.forEach((name, type) -> attributeDefinitions
				.add(AttributeDefinition.builder().attributeName(name).attributeType(type).build()));

		List<GlobalSecondaryIndex> globalIndexes = new ArrayList<>();
		List<LocalSecondaryIndex> localIndexes = new ArrayList<>();
		for (IndexDefinition index : indexes.values()) {
			if (index.type() == IndexType.LOCAL) {
				localIndexes.add(LocalSecondaryIndex.builder().indexName(index.name()).keySchema(index.keySchema())
						.projection(index.toProjection()).build());
			}
			else {
				GlobalSecondaryIndex.Builder globalIndex = GlobalSecondaryIndex.builder().indexName(index.name())
						.keySchema(index.keySchema()).projection(index.toProjection());
				if (tableCapacity != null) {
					globalIndex.provisionedThroughput(
							toThroughput(indexCapacities.getOrDefault(index.name(), tableCapacity)));
				}
				globalIndexes.add(globalIndex.build());
			}
		}

		CreateTableRequest.Builder builder = CreateTableRequest.builder().tableName(tableName).keySchema(tableKeySchema)
				.attributeDefinitions(attributeDefinitions);
		if (tableCapacity != null) {
			builder.billingMode(BillingMode.PROVISIONED).provisionedThroughput(toThroughput(tableCapacity));
		}
		else {
			builder.billingMode(BillingMode.PAY_PER_REQUEST);
		}
		if (!globalIndexes.isEmpty()) {
			builder.globalSecondaryIndexes(globalIndexes);
		}
		if (!localIndexes.isEmpty()) {
			builder.localSecondaryIndexes(localIndexes);
		}
		return builder;
	}

	/**
	 * Resolves the table's provisioned capacity from {@code entity} and every other {@code @Table} entity mapped to
	 * {@code tableName}. Entities that declare a billing mode must declare the same mode and capacity. The table is
	 * on-demand ({@code null}) unless one of them declares {@code PROVISIONED}.
	 */
	@Nullable
	private ProvisionedCapacity getTableCapacity(DynamoDbPersistentEntity<?> entity, String tableName) {
		DynamoDbPersistentEntity<?> declaredBy = entity.getBillingMode() != null ? entity : null;
		for (DynamoDbPersistentEntity<?> candidate : this.converter.getMappingContext().getPersistentEntities()) {
			if (candidate == entity || candidate.getBillingMode() == null || candidate.isSecondaryIndexView()
					|| candidate.isItemCollectionView() || !tableName.equals(candidate.getTableName())) {
				continue;
			}
			if (declaredBy == null) {
				declaredBy = candidate;
			}
			else if (candidate.getBillingMode() != declaredBy.getBillingMode()
					|| !Objects.equals(candidate.getProvisionedCapacity(), declaredBy.getProvisionedCapacity())) {
				throw new MappingException(String.format(
						"Table '%s' is mapped with billing %s by %s but %s by %s; every @Table entity that declares a "
								+ "billingMode for one table must declare the same billingMode, readCapacityUnits and "
								+ "writeCapacityUnits",
						tableName, describeBilling(declaredBy), declaredBy.getType().getName(),
						describeBilling(candidate), candidate.getType().getName()));
			}
		}
		return declaredBy != null ? declaredBy.getProvisionedCapacity() : null;
	}

	private static String describeBilling(DynamoDbPersistentEntity<?> entity) {
		ProvisionedCapacity capacity = entity.getProvisionedCapacity();
		return capacity == null ? String.valueOf(entity.getBillingMode())
				: entity.getBillingMode() + " " + capacity.readCapacityUnits() + "/" + capacity.writeCapacityUnits();
	}

	private static void collectIndexCapacity(DynamoDbPersistentEntity<?> view, String indexName, String tableName,
			@Nullable ProvisionedCapacity tableCapacity, Map<String, ProvisionedCapacity> indexCapacities) {
		ProvisionedCapacity capacity = view.getProvisionedCapacity();
		if (capacity == null) {
			return;
		}
		if (tableCapacity == null) {
			throw new MappingException(String.format(
					"@SecondaryIndex view %s (index '%s') declares readCapacityUnits/writeCapacityUnits, but table '%s' "
							+ "uses billingMode PAY_PER_REQUEST; declare billingMode PROVISIONED on its @Table entity "
							+ "or remove the index capacity",
					view.getType().getName(), indexName, tableName));
		}
		ProvisionedCapacity existing = indexCapacities.putIfAbsent(indexName, capacity);
		if (existing != null && !existing.equals(capacity)) {
			throw new MappingException(String.format(
					"Index '%s' on table '%s' is mapped with provisioned capacity %d/%d and %d/%d by different "
							+ "@SecondaryIndex views",
					indexName, tableName, existing.readCapacityUnits(), existing.writeCapacityUnits(),
					capacity.readCapacityUnits(), capacity.writeCapacityUnits()));
		}
	}

	private static ProvisionedThroughput toThroughput(ProvisionedCapacity capacity) {
		return ProvisionedThroughput.builder().readCapacityUnits(capacity.readCapacityUnits())
				.writeCapacityUnits(capacity.writeCapacityUnits()).build();
	}

	/**
	 * Returns the {@code @SecondaryIndex} views in the mapping context that resolve to {@code tableName}, ordered by
	 * index name. Views whose table cannot be resolved are skipped.
	 * @param tableName physical table name
	 * @return the matching index views
	 */
	public List<DynamoDbPersistentEntity<?>> getSecondaryIndexViewsFor(String tableName) {
		Assert.hasText(tableName, "Table name must not be empty");

		List<DynamoDbPersistentEntity<?>> views = new ArrayList<>();
		for (DynamoDbPersistentEntity<?> candidate : this.converter.getMappingContext().getPersistentEntities()) {
			if (!candidate.isSecondaryIndexView()) {
				continue;
			}
			String viewTableName;
			try {
				viewTableName = candidate.getTableName();
			}
			catch (IllegalStateException unresolvable) {
				continue;
			}
			if (tableName.equals(viewTableName)) {
				views.add(candidate);
			}
		}
		views.sort(Comparator.comparing(view -> Objects.requireNonNull(view.getIndexName())));
		return views;
	}

	/**
	 * Resolves the DynamoDB scalar type of a key property. Explicit {@code @KeyScalarType} metadata is used for domain
	 * key types written through custom global converters. Property-level converters are rejected because key-only
	 * operations cannot apply them consistently. Without explicit metadata, only native key types whose representation
	 * is known to be {@code S}, {@code N}, or {@code B} are accepted.
	 * @param property a key property
	 * @return the scalar attribute type
	 */
	protected ScalarAttributeType getAttributeType(DynamoDbPersistentProperty property) {
		if (this.converter.hasPropertyValueConverter(property)) {
			throw new MappingException(String.format(
					"Cannot derive a key schema for %s.%s because it uses a property-level value converter; "
							+ "property-level converters are not supported on @PartitionKey or @SortKey properties",
					property.getOwner().getType().getName(), property.getName()));
		}

		ScalarAttributeType explicit = validateExplicitType(property, property.getKeyScalarType());
		if (explicit != null) {
			return explicit;
		}

		Class<?> propertyType = ClassUtils.resolvePrimitiveIfNecessary(property.getType());
		Class<?> writtenType = this.converter.getCustomConversions().getCustomWriteTarget(propertyType).orElse(null);
		if (writtenType != null) {
			writtenType = ClassUtils.resolvePrimitiveIfNecessary(writtenType);
			if (AttributeValue.class.equals(writtenType)) {
				throw ambiguousConvertedKey(property, propertyType);
			}
			ScalarAttributeType inferred = inferNativeType(writtenType);
			if (inferred == null) {
				throw unsupportedKeyType(property, writtenType);
			}
			return inferred;
		}

		ScalarAttributeType inferred = inferNativeType(propertyType);
		if (inferred != null) {
			return inferred;
		}
		throw unsupportedKeyType(property, propertyType);
	}

	@Nullable
	private static ScalarAttributeType inferNativeType(Class<?> type) {
		if (Number.class.isAssignableFrom(type)) {
			return ScalarAttributeType.N;
		}
		if (byte[].class.equals(type)) {
			return ScalarAttributeType.B;
		}
		if (String.class.equals(type) || UUID.class.equals(type) || URL.class.equals(type)
				|| Date.class.isAssignableFrom(type) || LocalDate.class.equals(type) || LocalDateTime.class.equals(type)
				|| ZoneId.class.isAssignableFrom(type) || Instant.class.equals(type) || type.isEnum()) {
			return ScalarAttributeType.S;
		}
		return null;
	}

	@Nullable
	private static ScalarAttributeType validateExplicitType(DynamoDbPersistentProperty property,
			@Nullable ScalarAttributeType explicit) {
		if (explicit == null) {
			return null;
		}
		if (explicit != ScalarAttributeType.S && explicit != ScalarAttributeType.N
				&& explicit != ScalarAttributeType.B) {
			throw new MappingException(String.format(
					"%s.%s declares unsupported @KeyScalarType(%s); DynamoDB key attributes support only S, N, or B",
					property.getOwner().getType().getName(), property.getName(), explicit));
		}
		return explicit;
	}

	private static MappingException ambiguousConvertedKey(DynamoDbPersistentProperty property, Class<?> propertyType) {
		return new MappingException(String.format(
				"Cannot infer the DynamoDB scalar type of key property %s.%s: custom conversion from %s to "
						+ "AttributeValue can produce S, N, B, or an unsupported value; declare @KeyScalarType(S), "
						+ "@KeyScalarType(N), or @KeyScalarType(B)",
				property.getOwner().getType().getName(), property.getName(), propertyType.getName()));
	}

	private static MappingException unsupportedKeyType(DynamoDbPersistentProperty property, Class<?> type) {
		return new MappingException(String.format(
				"Cannot derive a DynamoDB key scalar type for %s.%s of type %s; DynamoDB key attributes support only "
						+ "String (S), Number (N), or Binary (B). Add a global converter and declare @KeyScalarType",
				property.getOwner().getType().getName(), property.getName(), type.getName()));
	}

	private List<KeySchemaElement> getTableKeySchema(DynamoDbPersistentEntity<?> entity,
			Map<String, ScalarAttributeType> attributeTypes) {

		List<KeySchemaElement> elements = new ArrayList<>(2);
		addKeyElement(entity.getRequiredIdProperty(), KeyType.HASH, elements, attributeTypes, entity);

		DynamoDbPersistentProperty sortKey = entity.getKeySchema().singleSortKey();
		String templateSortKeyColumn = KeyTemplateResolver.forEntity(entity).baseTableSortKeyColumn();
		if (sortKey != null) {
			addKeyElement(sortKey, KeyType.RANGE, elements, attributeTypes, entity);
		}
		else if (templateSortKeyColumn != null) {
			defineAttribute(attributeTypes, templateSortKeyColumn, ScalarAttributeType.S, entity);
			elements.add(keyElement(templateSortKeyColumn, KeyType.RANGE));
		}
		return elements;
	}

	private IndexDefinition getIndexDefinition(DynamoDbPersistentEntity<?> view,
			DynamoDbPersistentEntity<?> tableEntity, List<KeySchemaElement> tableKeySchema,
			Map<String, ScalarAttributeType> attributeTypes) {

		if (!view.isSecondaryIndexView()) {
			throw new MappingException(view.getType().getName() + " is not a @SecondaryIndex view");
		}
		String indexName = view.getIndexName();
		if (indexName == null || indexName.isEmpty()) {
			throw new MappingException(
					"@SecondaryIndex view " + view.getType().getName() + " does not declare an index name");
		}
		IndexType indexType = Objects.requireNonNull(view.getIndexType());

		IndexKeySchema keySchema = view.getKeySchema();
		List<KeySchemaElement> elements = new ArrayList<>();
		for (DynamoDbPersistentProperty partitionKey : keySchema.partitionKeys()) {
			addKeyElement(partitionKey, KeyType.HASH, elements, attributeTypes, view);
		}
		for (DynamoDbPersistentProperty sortKey : keySchema.sortKeys()) {
			addKeyElement(sortKey, KeyType.RANGE, elements, attributeTypes, view);
		}

		if (indexType == IndexType.LOCAL) {
			verifyLocalIndex(view, indexName, elements, tableEntity, tableKeySchema);
		}
		IndexProjection projection = Objects.requireNonNull(view.getIndexProjection());
		List<String> nonKeyAttributes = view.getIndexNonKeyAttributes().stream().sorted().toList();
		return new IndexDefinition(indexName, indexType, List.copyOf(elements), projection, nonKeyAttributes);
	}

	private static void verifyLocalIndex(DynamoDbPersistentEntity<?> view, String indexName,
			List<KeySchemaElement> indexKeySchema, DynamoDbPersistentEntity<?> tableEntity,
			List<KeySchemaElement> tableKeySchema) {
		if (tableKeySchema.size() < 2) {
			throw new MappingException(String.format(
					"LOCAL @SecondaryIndex view %s (index '%s') requires a table with a sort key, but %s declares "
							+ "only a partition key",
					view.getType().getName(), indexName, tableEntity.getType().getName()));
		}
		String tablePartitionKey = tableKeySchema.get(0).attributeName();
		String indexPartitionKey = indexKeySchema.get(0).attributeName();
		if (!tablePartitionKey.equals(indexPartitionKey)) {
			throw new MappingException(String.format(
					"LOCAL @SecondaryIndex view %s (index '%s') must use the table partition key '%s' as its "
							+ "@PartitionKey but uses '%s'",
					view.getType().getName(), indexName, tablePartitionKey, indexPartitionKey));
		}
	}

	private record IndexDefinition(String name, IndexType type, List<KeySchemaElement> keySchema,
			IndexProjection projection, List<String> nonKeyAttributes) {

		Projection toProjection() {
			Projection.Builder builder = Projection.builder().projectionType(ProjectionType.valueOf(projection.name()));
			if (projection == IndexProjection.INCLUDE) {
				builder.nonKeyAttributes(nonKeyAttributes);
			}
			return builder.build();
		}

		@Override
		public String toString() {
			return type + " " + keySchema + " projection " + projection
					+ (nonKeyAttributes.isEmpty() ? "" : " " + nonKeyAttributes);
		}
	}

	private void addKeyElement(DynamoDbPersistentProperty property, KeyType keyType, List<KeySchemaElement> target,
			Map<String, ScalarAttributeType> attributeTypes, DynamoDbPersistentEntity<?> owner) {
		String column = property.getColumnName();
		defineAttribute(attributeTypes, column, getAttributeType(property), owner);
		target.add(keyElement(column, keyType));
	}

	private static void defineAttribute(Map<String, ScalarAttributeType> attributeTypes, String column,
			ScalarAttributeType type, DynamoDbPersistentEntity<?> owner) {
		ScalarAttributeType existing = attributeTypes.putIfAbsent(column, type);
		if (existing != null && existing != type) {
			throw new MappingException(String.format(
					"Key attribute '%s' is mapped as %s by %s but as %s by another entity on the same table", column,
					type, owner.getType().getName(), existing));
		}
	}

	private static KeySchemaElement keyElement(String column, KeyType keyType) {
		return KeySchemaElement.builder().attributeName(column).keyType(keyType).build();
	}

	private DynamoDbPersistentEntity<?> getRequiredPersistentEntity(Class<?> entityClass) {
		Assert.notNull(entityClass, "Entity class must not be null");
		return this.converter.getMappingContext().getRequiredPersistentEntity(entityClass);
	}
}
