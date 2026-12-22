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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.awspring.spring.data.dynamodb.core.converter.DynamoDbConversions;
import io.awspring.spring.data.dynamodb.core.converter.MappingDynamoDbConverter;
import io.awspring.spring.data.dynamodb.core.mapping.Column;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbMappingContext;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbPersistentProperty;
import io.awspring.spring.data.dynamodb.core.mapping.IndexProjection;
import io.awspring.spring.data.dynamodb.core.mapping.IndexType;
import io.awspring.spring.data.dynamodb.core.mapping.KeyScalarType;
import io.awspring.spring.data.dynamodb.core.mapping.PartitionKey;
import io.awspring.spring.data.dynamodb.core.mapping.ProvisionedCapacity;
import io.awspring.spring.data.dynamodb.core.mapping.SecondaryIndex;
import io.awspring.spring.data.dynamodb.core.mapping.SortKey;
import io.awspring.spring.data.dynamodb.core.mapping.SortKeyTemplate;
import io.awspring.spring.data.dynamodb.core.mapping.Table;
import io.awspring.spring.data.dynamodb.core.mapping.TableBillingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.PropertyValueConversions;
import org.springframework.data.convert.PropertyValueConverter;
import org.springframework.data.convert.ValueConversionContext;
import org.springframework.data.convert.ValueConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.data.mapping.MappingException;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndex;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.LocalSecondaryIndex;
import software.amazon.awssdk.services.dynamodb.model.ProjectionType;
import software.amazon.awssdk.services.dynamodb.model.ProvisionedThroughput;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

@DisplayName("DynamoDbSchemaFactory -- derives CreateTable requests from the mapping")
class DynamoDbSchemaFactoryTest {

	private static DynamoDbSchemaFactory factoryFor(Class<?>... entities) {
		return factoryFor(new DynamoDbConversions(List.of()), null, entities);
	}

	private static DynamoDbSchemaFactory factoryFor(DynamoDbConversions conversions,
			PropertyValueConversions propertyValueConversions, Class<?>... entities) {
		return new DynamoDbSchemaFactory(converterFor(conversions, propertyValueConversions, entities));
	}

	private static MappingDynamoDbConverter converterFor(DynamoDbConversions conversions,
			PropertyValueConversions propertyValueConversions, Class<?>... entities) {
		DynamoDbMappingContext context = new DynamoDbMappingContext();
		context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
		context.setInitialEntitySet(Set.of(entities));
		context.afterPropertiesSet();
		MappingDynamoDbConverter converter = new MappingDynamoDbConverter(context);
		converter.setCustomConversions(conversions);
		converter.setPropertyValueConversions(propertyValueConversions);
		converter.afterPropertiesSet();
		return converter;
	}

	private static KeySchemaElement key(String attribute, KeyType keyType) {
		return KeySchemaElement.builder().attributeName(attribute).keyType(keyType).build();
	}

	private static AttributeDefinition attribute(String name, ScalarAttributeType type) {
		return AttributeDefinition.builder().attributeName(name).attributeType(type).build();
	}

	private static GlobalSecondaryIndex gsi(CreateTableRequest request, String indexName) {
		return request.globalSecondaryIndexes().stream().filter(index -> index.indexName().equals(indexName))
				.findFirst().orElseThrow();
	}

	@Nested
	@DisplayName("Table key schema")
	class TableKeySchema {

		@Test
		@DisplayName("uses @PartitionKey and @SortKey with types derived from the property types")
		void partitionAndSortKey() {
			CreateTableRequest request = factoryFor(Order.class).getCreateTableRequestFor(Order.class).build();

			assertEquals("orders", request.tableName());
			assertEquals(BillingMode.PAY_PER_REQUEST, request.billingMode());
			assertEquals(List.of(key("customerId", KeyType.HASH), key("orderNumber", KeyType.RANGE)),
					request.keySchema());
			assertEquals(List.of(attribute("customerId", ScalarAttributeType.S),
					attribute("orderNumber", ScalarAttributeType.N)), request.attributeDefinitions());
			assertTrue(request.globalSecondaryIndexes().isEmpty());
			assertTrue(request.localSecondaryIndexes().isEmpty());
		}

		@Test
		@DisplayName("uses only the partition key when the entity has no sort key")
		void partitionKeyOnly() {
			CreateTableRequest request = factoryFor(Product.class).getCreateTableRequestFor(Product.class).build();

			assertEquals(List.of(key("productId", KeyType.HASH)), request.keySchema());
			assertEquals(List.of(attribute("productId", ScalarAttributeType.S)), request.attributeDefinitions());
		}

		@Test
		@DisplayName("uses the sk column of a base-table @SortKeyTemplate as a String sort key")
		void sortKeyTemplate() {
			CreateTableRequest request = factoryFor(TemplatedMatch.class).getCreateTableRequestFor(TemplatedMatch.class)
					.build();

			assertEquals(List.of(key("tournamentId", KeyType.HASH), key("sk", KeyType.RANGE)), request.keySchema());
			assertEquals(
					List.of(attribute("tournamentId", ScalarAttributeType.S), attribute("sk", ScalarAttributeType.S)),
					request.attributeDefinitions());
		}

		@Test
		@DisplayName("rejects a view passed instead of a @Table entity")
		void rejectsView() {
			DynamoDbSchemaFactory factory = factoryFor(Order.class, OrdersByStatus.class);

			assertThrows(MappingException.class, () -> factory.getCreateTableRequestFor(OrdersByStatus.class));
		}
	}

	@Nested
	@DisplayName("Secondary indexes")
	class SecondaryIndexes {

		@Test
		@DisplayName("creates a GLOBAL view as a GSI with projection ALL by default")
		void globalIndexDefaultsToAll() {
			CreateTableRequest request = factoryFor(Order.class, OrdersByStatus.class)
					.getCreateTableRequestFor(Order.class).build();

			GlobalSecondaryIndex index = gsi(request, "by_status");
			assertEquals(List.of(key("status", KeyType.HASH), key("orderNumber", KeyType.RANGE)), index.keySchema());
			assertEquals(ProjectionType.ALL, index.projection().projectionType());
			assertTrue(index.projection().nonKeyAttributes().isEmpty());
			assertTrue(request.attributeDefinitions().contains(attribute("status", ScalarAttributeType.S)));
		}

		@Test
		@DisplayName("creates a multi-attribute GSI key in annotation order")
		void multiAttributeGlobalIndex() {
			CreateTableRequest request = factoryFor(Order.class, OrdersByRegionAndStatus.class)
					.getCreateTableRequestFor(Order.class).build();

			assertEquals(List.of(key("region", KeyType.HASH), key("status", KeyType.HASH)),
					gsi(request, "by_region_status").keySchema());
		}

		@Test
		@DisplayName("creates a LOCAL view as an LSI on the table partition key")
		void localIndex() {
			CreateTableRequest request = factoryFor(Order.class, OrdersByRegion.class)
					.getCreateTableRequestFor(Order.class).build();

			assertTrue(request.globalSecondaryIndexes().isEmpty());
			LocalSecondaryIndex index = request.localSecondaryIndexes().get(0);
			assertEquals("by_region", index.indexName());
			assertEquals(List.of(key("customerId", KeyType.HASH), key("region", KeyType.RANGE)), index.keySchema());
			assertEquals(ProjectionType.ALL, index.projection().projectionType());
		}

		@Test
		@DisplayName("creates one index when two views map the same index identically")
		void identicalViewsShareOneIndex() {
			CreateTableRequest request = factoryFor(Order.class, OrdersByStatus.class, OrderSummariesByStatus.class)
					.getCreateTableRequestFor(Order.class).build();

			assertEquals(1, request.globalSecondaryIndexes().size());
		}

		@Test
		@DisplayName("rejects a LOCAL view that does not use the table partition key")
		void rejectsLocalIndexOnOtherPartitionKey() {
			DynamoDbSchemaFactory factory = factoryFor(Order.class, LocalOnWrongPartitionKey.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(Order.class));
			assertTrue(ex.getMessage().contains("table partition key 'customerId'"), ex.getMessage());
		}

		@Test
		@DisplayName("rejects a LOCAL view on a table without a sort key")
		void rejectsLocalIndexWithoutTableSortKey() {
			DynamoDbSchemaFactory factory = factoryFor(Product.class, LocalOnPartitionOnlyTable.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(Product.class));
			assertTrue(ex.getMessage().contains("requires a table with a sort key"), ex.getMessage());
		}

		@Test
		@DisplayName("rejects one key attribute mapped with two different types")
		void rejectsConflictingAttributeTypes() {
			DynamoDbSchemaFactory factory = factoryFor(Order.class, NumericCustomerView.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(Order.class));
			assertTrue(ex.getMessage().contains("customerId"), ex.getMessage());
		}

		@Test
		@DisplayName("skips views that belong to another table")
		void ignoresViewsOfOtherTables() {
			CreateTableRequest request = factoryFor(Order.class, Product.class, OrdersByStatus.class)
					.getCreateTableRequestFor(Product.class).build();

			assertTrue(request.globalSecondaryIndexes().isEmpty());
		}
	}

	@Nested
	@DisplayName("Index projection")
	class Projection {

		@Test
		@DisplayName("creates a KEYS_ONLY projection")
		void keysOnly() {
			CreateTableRequest request = factoryFor(Order.class, OrderKeysByStatus.class)
					.getCreateTableRequestFor(Order.class).build();

			software.amazon.awssdk.services.dynamodb.model.Projection projection = gsi(request, "keys_by_status")
					.projection();
			assertEquals(ProjectionType.KEYS_ONLY, projection.projectionType());
			assertTrue(projection.nonKeyAttributes().isEmpty());
		}

		@Test
		@DisplayName("creates an INCLUDE projection with the declared non-key attributes")
		void include() {
			CreateTableRequest request = factoryFor(Order.class, OrderTotalsByStatus.class)
					.getCreateTableRequestFor(Order.class).build();

			software.amazon.awssdk.services.dynamodb.model.Projection projection = gsi(request, "totals_by_status")
					.projection();
			assertEquals(ProjectionType.INCLUDE, projection.projectionType());
			assertEquals(List.of("region", "total"), projection.nonKeyAttributes());
		}

		@Test
		@DisplayName("applies the projection to a LOCAL index")
		void localIndexProjection() {
			CreateTableRequest request = factoryFor(Order.class, OrderKeysByRegion.class)
					.getCreateTableRequestFor(Order.class).build();

			assertEquals(ProjectionType.KEYS_ONLY,
					request.localSecondaryIndexes().get(0).projection().projectionType());
		}

		@Test
		@DisplayName("rejects two views of one index with different projections")
		void rejectsConflictingProjections() {
			DynamoDbSchemaFactory factory = factoryFor(Order.class, OrdersByStatus.class, OrderKeysByStatusAlias.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(Order.class));
			assertTrue(ex.getMessage().contains("by_status"), ex.getMessage());
		}
	}

	@Nested
	@DisplayName("Converted key scalar types")
	class ConvertedKeyScalarTypes {

		@Test
		@DisplayName("uses explicit N and B metadata for domain keys written to AttributeValue")
		void explicitScalarTypesForConvertedKeys() {
			DynamoDbConversions conversions = new DynamoDbConversions(
					List.of(NumericIdToAttributeValue.INSTANCE, BinaryIdToAttributeValue.INSTANCE));
			MappingDynamoDbConverter numericConverter = converterFor(conversions, null,
					NumericConvertedKeyEntity.class);
			MappingDynamoDbConverter binaryConverter = converterFor(conversions, null, BinaryConvertedKeyEntity.class);

			CreateTableRequest numeric = new DynamoDbSchemaFactory(numericConverter)
					.getCreateTableRequestFor(NumericConvertedKeyEntity.class).build();
			CreateTableRequest binary = new DynamoDbSchemaFactory(binaryConverter)
					.getCreateTableRequestFor(BinaryConvertedKeyEntity.class).build();
			Map<String, AttributeValue> numericKey = new HashMap<>();
			Map<String, AttributeValue> binaryKey = new HashMap<>();
			numericConverter.writeKey(new NumericId("42"), numericKey,
					numericConverter.getMappingContext().getRequiredPersistentEntity(NumericConvertedKeyEntity.class));
			binaryConverter.writeKey(new BinaryId(new byte[] { 1, 2 }), binaryKey,
					binaryConverter.getMappingContext().getRequiredPersistentEntity(BinaryConvertedKeyEntity.class));

			assertEquals(List.of(attribute("id", ScalarAttributeType.N)), numeric.attributeDefinitions());
			assertEquals(List.of(attribute("id", ScalarAttributeType.B)), binary.attributeDefinitions());
			assertEquals("42", numericKey.get("id").n());
			assertArrayEquals(new byte[] { 1, 2 }, binaryKey.get("id").b().asByteArray());
		}

		@Test
		@DisplayName("fails instead of guessing S for an ambiguous converted domain key")
		void ambiguousConvertedKeyFails() {
			DynamoDbConversions conversions = new DynamoDbConversions(List.of(NumericIdToAttributeValue.INSTANCE));
			DynamoDbSchemaFactory factory = factoryFor(conversions, null, AmbiguousConvertedKeyEntity.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(AmbiguousConvertedKeyEntity.class));

			assertTrue(ex.getMessage().contains("Cannot infer") || ex.getMessage().contains("Cannot derive"),
					ex.getMessage());
			assertTrue(ex.getMessage().contains("@KeyScalarType"), ex.getMessage());
		}

		@Test
		@DisplayName("rejects Boolean keys because DynamoDB supports only S, N, and B key attributes")
		void booleanKeyFails() {
			DynamoDbSchemaFactory factory = factoryFor(BooleanKeyEntity.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(BooleanKeyEntity.class));

			assertTrue(ex.getMessage().contains("support only String (S), Number (N), or Binary (B)"), ex.getMessage());
		}

		@Test
		@DisplayName("rejects unsupported explicit scalar metadata")
		void unsupportedExplicitScalarFails() {
			DynamoDbSchemaFactory factory = factoryFor(UnsupportedExplicitKeyEntity.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(UnsupportedExplicitKeyEntity.class));

			assertTrue(ex.getMessage().contains("support only S, N, or B"), ex.getMessage());
		}

		@Test
		@DisplayName("fails fast for a property-level converter on a key")
		void propertyConverterOnKeyFails() {
			PropertyValueConversions propertyConversions = PropertyValueConversions.simple(registrar -> {
			});
			DynamoDbSchemaFactory factory = factoryFor(new DynamoDbConversions(List.of()), propertyConversions,
					PropertyConvertedKeyEntity.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(PropertyConvertedKeyEntity.class));

			assertTrue(ex.getMessage().contains("property-level converters are not supported"), ex.getMessage());
		}
	}

	@Nested
	@DisplayName("Billing")
	class Billing {

		@Test
		@DisplayName("uses PAY_PER_REQUEST without capacity when no @Table entity declares a billing mode")
		void onDemandByDefault() {
			CreateTableRequest request = factoryFor(Order.class, OrdersByStatus.class)
					.getCreateTableRequestFor(Order.class).build();

			assertEquals(BillingMode.PAY_PER_REQUEST, request.billingMode());
			assertNull(request.provisionedThroughput());
			assertNull(gsi(request, "by_status").provisionedThroughput());
		}

		@Test
		@DisplayName("uses the declared capacity for the table and for GSIs that declare none")
		void provisionedTable() {
			CreateTableRequest request = factoryFor(ProvisionedOrder.class, ProvisionedOrdersByStatus.class,
					ProvisionedOrdersByRegion.class, ProvisionedOrdersByCustomerRegion.class)
					.getCreateTableRequestFor(ProvisionedOrder.class).build();

			assertEquals(BillingMode.PROVISIONED, request.billingMode());
			assertEquals(throughput(5, 5), request.provisionedThroughput());
			assertEquals(throughput(5, 5), gsi(request, "p_by_status").provisionedThroughput());
			assertEquals(throughput(2, 3), gsi(request, "p_by_region").provisionedThroughput());
			assertEquals("p_by_customer_region", request.localSecondaryIndexes().get(0).indexName());
		}

		@Test
		@DisplayName("takes the billing mode from another @Table entity on the same table")
		void billingFromAnotherEntityOnTheTable() {
			CreateTableRequest request = factoryFor(ProvisionedOrder.class, ProvisionedOrderNote.class)
					.getCreateTableRequestFor(ProvisionedOrderNote.class).build();

			assertEquals(BillingMode.PROVISIONED, request.billingMode());
			assertEquals(throughput(5, 5), request.provisionedThroughput());
		}

		@Test
		@DisplayName("rejects entities on one table that declare different capacities")
		void rejectsConflictingCapacities() {
			DynamoDbSchemaFactory factory = factoryFor(ProvisionedOrder.class, OverProvisionedOrder.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(ProvisionedOrder.class));
			assertTrue(ex.getMessage().contains("PROVISIONED 5/5") && ex.getMessage().contains("PROVISIONED 10/10"),
					ex.getMessage());
		}

		@Test
		@DisplayName("rejects entities on one table that declare different billing modes")
		void rejectsConflictingModes() {
			DynamoDbSchemaFactory factory = factoryFor(ProvisionedOrder.class, OnDemandOrder.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(ProvisionedOrder.class));
			assertTrue(ex.getMessage().contains("PAY_PER_REQUEST"), ex.getMessage());
		}

		@Test
		@DisplayName("rejects GSI capacity on an on-demand table")
		void rejectsIndexCapacityOnOnDemandTable() {
			DynamoDbSchemaFactory factory = factoryFor(Order.class, CapacityOnOnDemandTable.class);

			MappingException ex = assertThrows(MappingException.class,
					() -> factory.getCreateTableRequestFor(Order.class));
			assertTrue(ex.getMessage().contains("uses billingMode PAY_PER_REQUEST"), ex.getMessage());
		}

		@Test
		@DisplayName("exposes null billing for an entity that declares none")
		void unsetBillingIsNull() {
			DynamoDbMappingContext context = new DynamoDbMappingContext();

			assertNull(context.getRequiredPersistentEntity(Order.class).getBillingMode());
			assertNull(context.getRequiredPersistentEntity(Order.class).getProvisionedCapacity());
			assertEquals(TableBillingMode.PROVISIONED,
					context.getRequiredPersistentEntity(ProvisionedOrder.class).getBillingMode());
			assertEquals(new ProvisionedCapacity(5, 5),
					context.getRequiredPersistentEntity(ProvisionedOrder.class).getProvisionedCapacity());
		}

		private static ProvisionedThroughput throughput(long read, long write) {
			return ProvisionedThroughput.builder().readCapacityUnits(read).writeCapacityUnits(write).build();
		}
	}

	@Test
	@DisplayName("exposes ALL and no non-key attributes for a view without an explicit projection")
	void entityDefaults() {
		DynamoDbMappingContext context = new DynamoDbMappingContext();

		assertEquals(IndexProjection.ALL,
				context.getRequiredPersistentEntity(OrdersByStatus.class).getIndexProjection());
		assertEquals(IndexType.GLOBAL, context.getRequiredPersistentEntity(OrdersByStatus.class).getIndexType());
		assertTrue(context.getRequiredPersistentEntity(OrdersByStatus.class).getIndexNonKeyAttributes().isEmpty());
		assertNull(context.getRequiredPersistentEntity(Order.class).getIndexProjection());
		assertNull(context.getRequiredPersistentEntity(Order.class).getIndexType());
	}

	record NumericId(String value) {
	}

	record BinaryId(byte[] value) {
	}

	@WritingConverter
	enum NumericIdToAttributeValue implements Converter<NumericId, AttributeValue> {
		INSTANCE;

		@Override
		public AttributeValue convert(NumericId source) {
			return AttributeValue.fromN(source.value());
		}
	}

	@WritingConverter
	enum BinaryIdToAttributeValue implements Converter<BinaryId, AttributeValue> {
		INSTANCE;

		@Override
		public AttributeValue convert(BinaryId source) {
			return AttributeValue.fromB(software.amazon.awssdk.core.SdkBytes.fromByteArray(source.value()));
		}
	}

	@Table("numeric_converted_key")
	static class NumericConvertedKeyEntity {
		@PartitionKey
		@KeyScalarType(ScalarAttributeType.N)
		NumericId id;
	}

	@Table("binary_converted_key")
	static class BinaryConvertedKeyEntity {
		@PartitionKey
		@KeyScalarType(ScalarAttributeType.B)
		BinaryId id;
	}

	@Table("ambiguous_converted_key")
	static class AmbiguousConvertedKeyEntity {
		@PartitionKey
		NumericId id;
	}

	@Table("boolean_key")
	static class BooleanKeyEntity {
		@PartitionKey
		Boolean id;
	}

	@Table("unsupported_explicit_key")
	static class UnsupportedExplicitKeyEntity {
		@PartitionKey
		@KeyScalarType(ScalarAttributeType.UNKNOWN_TO_SDK_VERSION)
		String id;
	}

	@Table("property_converted_key")
	static class PropertyConvertedKeyEntity {
		@PartitionKey
		@KeyScalarType(ScalarAttributeType.N)
		@ValueConverter(NumericStringPropertyConverter.class)
		String id;
	}

	static class NumericStringPropertyConverter implements
			PropertyValueConverter<String, AttributeValue, ValueConversionContext<DynamoDbPersistentProperty>> {

		@Override
		public String read(AttributeValue value, ValueConversionContext<DynamoDbPersistentProperty> context) {
			return value.n();
		}

		@Override
		public AttributeValue write(String value, ValueConversionContext<DynamoDbPersistentProperty> context) {
			return AttributeValue.fromN(value);
		}
	}

	@Table("orders")
	static class Order {
		@PartitionKey
		String customerId;
		@SortKey
		long orderNumber;
		String status;
		String region;
		long total;
	}

	@Table("products")
	static class Product {
		@PartitionKey
		String productId;
	}

	@Table("templated_matches")
	@SortKeyTemplate("MATCH#{year}")
	static class TemplatedMatch {
		@PartitionKey
		String tournamentId;
		int year;
	}

	@SecondaryIndex(name = "by_status", tableName = "orders")
	static class OrdersByStatus {
		@PartitionKey
		@Column("status")
		String status;
		@SortKey
		@Column("orderNumber")
		long orderNumber;
	}

	@SecondaryIndex(name = "by_status", tableName = "orders")
	static class OrderSummariesByStatus {
		@PartitionKey
		@Column("status")
		String status;
		@SortKey
		@Column("orderNumber")
		long orderNumber;
		@Column("total")
		long total;
	}

	@SecondaryIndex(name = "by_status", tableName = "orders", projection = IndexProjection.KEYS_ONLY)
	static class OrderKeysByStatusAlias {
		@PartitionKey
		@Column("status")
		String status;
		@SortKey
		@Column("orderNumber")
		long orderNumber;
	}

	@SecondaryIndex(name = "by_region_status", tableName = "orders")
	static class OrdersByRegionAndStatus {
		@PartitionKey(order = 0)
		@Column("region")
		String region;
		@PartitionKey(order = 1)
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "by_region", tableName = "orders", type = IndexType.LOCAL)
	static class OrdersByRegion {
		@PartitionKey
		@Column("customerId")
		String customerId;
		@SortKey
		@Column("region")
		String region;
	}

	@SecondaryIndex(name = "keys_by_region", tableName = "orders", type = IndexType.LOCAL, projection = IndexProjection.KEYS_ONLY)
	static class OrderKeysByRegion {
		@PartitionKey
		@Column("customerId")
		String customerId;
		@SortKey
		@Column("region")
		String region;
	}

	@SecondaryIndex(name = "keys_by_status", tableName = "orders", projection = IndexProjection.KEYS_ONLY)
	static class OrderKeysByStatus {
		@PartitionKey
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "totals_by_status", tableName = "orders", projection = IndexProjection.INCLUDE, nonKeyAttributes = {
			"total", "region" })
	static class OrderTotalsByStatus {
		@PartitionKey
		@Column("status")
		String status;
		@Column("total")
		long total;
	}

	@SecondaryIndex(name = "wrong_local", tableName = "orders", type = IndexType.LOCAL)
	static class LocalOnWrongPartitionKey {
		@PartitionKey
		@Column("status")
		String status;
		@SortKey
		@Column("region")
		String region;
	}

	@SecondaryIndex(name = "local_on_products", tableName = "products", type = IndexType.LOCAL)
	static class LocalOnPartitionOnlyTable {
		@PartitionKey
		@Column("productId")
		String productId;
		@SortKey
		@Column("region")
		String region;
	}

	@SecondaryIndex(name = "by_numeric_customer", tableName = "orders")
	static class NumericCustomerView {
		@PartitionKey
		@Column("customerId")
		long customerId;
	}

	@Table(tableName = "provisioned_orders", billingMode = TableBillingMode.PROVISIONED, readCapacityUnits = 5, writeCapacityUnits = 5)
	static class ProvisionedOrder {
		@PartitionKey
		String customerId;
		@SortKey
		String orderId;
		String status;
		String region;
	}

	@Table("provisioned_orders")
	static class ProvisionedOrderNote {
		@PartitionKey
		String customerId;
		@SortKey
		String orderId;
	}

	@Table(tableName = "provisioned_orders", billingMode = TableBillingMode.PROVISIONED, readCapacityUnits = 10, writeCapacityUnits = 10)
	static class OverProvisionedOrder {
		@PartitionKey
		String customerId;
		@SortKey
		String orderId;
	}

	@Table(tableName = "provisioned_orders", billingMode = TableBillingMode.PAY_PER_REQUEST)
	static class OnDemandOrder {
		@PartitionKey
		String customerId;
		@SortKey
		String orderId;
	}

	@SecondaryIndex(name = "p_by_status", tableName = "provisioned_orders")
	static class ProvisionedOrdersByStatus {
		@PartitionKey
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "p_by_region", tableName = "provisioned_orders", readCapacityUnits = 2, writeCapacityUnits = 3)
	static class ProvisionedOrdersByRegion {
		@PartitionKey
		@Column("region")
		String region;
	}

	@SecondaryIndex(name = "p_by_customer_region", tableName = "provisioned_orders", type = IndexType.LOCAL)
	static class ProvisionedOrdersByCustomerRegion {
		@PartitionKey
		@Column("customerId")
		String customerId;
		@SortKey
		@Column("region")
		String region;
	}

	@SecondaryIndex(name = "capacity_on_demand", tableName = "orders", readCapacityUnits = 1, writeCapacityUnits = 1)
	static class CapacityOnOnDemandTable {
		@PartitionKey
		@Column("status")
		String status;
	}
}
