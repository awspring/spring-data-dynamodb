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
package io.awspring.spring.data.dynamodb.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.awspring.spring.data.dynamodb.FlociTestContainer;
import io.awspring.spring.data.dynamodb.core.DynamoDbAdminTemplate;
import io.awspring.spring.data.dynamodb.core.converter.MappingDynamoDbConverter;
import io.awspring.spring.data.dynamodb.core.mapping.Column;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbMappingContext;
import io.awspring.spring.data.dynamodb.core.mapping.IndexProjection;
import io.awspring.spring.data.dynamodb.core.mapping.IndexType;
import io.awspring.spring.data.dynamodb.core.mapping.ItemCollectionMember;
import io.awspring.spring.data.dynamodb.core.mapping.ItemCollectionView;
import io.awspring.spring.data.dynamodb.core.mapping.PartitionKey;
import io.awspring.spring.data.dynamodb.core.mapping.SecondaryIndex;
import io.awspring.spring.data.dynamodb.core.mapping.SortKey;
import io.awspring.spring.data.dynamodb.core.mapping.SortKeyTemplate;
import io.awspring.spring.data.dynamodb.core.mapping.Table;
import io.awspring.spring.data.dynamodb.core.mapping.TableBillingMode;
import io.awspring.spring.data.dynamodb.request.DynamoDbQueryRequest;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.waiters.WaiterOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndexDescription;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.LocalSecondaryIndexDescription;
import software.amazon.awssdk.services.dynamodb.model.ProjectionType;
import software.amazon.awssdk.services.dynamodb.model.TableDescription;
import software.amazon.awssdk.services.dynamodb.model.TableStatus;

@DisplayName("DynamoDbAdminTemplate -- creates and deletes tables from the mapping")
class DynamoDbAdminTemplateIntegrationTest extends FlociTestContainer {

	private static final String ORDERS = "admin_it_orders";
	private static final String MATCHES = "admin_it_matches";
	private static final String RENAMED = "admin_it_renamed";
	private static final String PROVISIONED = "admin_it_provisioned";

	private DynamoDbAdminTemplate admin;

	@BeforeEach
	void setUp() {
		DynamoDbClient client = DynamoDbClient.builder().region(Region.of(floci.getRegion()))
				.endpointOverride(URI.create(floci.getEndpoint())).credentialsProvider(StaticCredentialsProvider
						.create(AwsBasicCredentials.create(floci.getAccessKey(), floci.getSecretKey())))
				.build();
		DynamoDbMappingContext mappingContext = new DynamoDbMappingContext();
		mappingContext.setInitialEntitySet(Set.of(AdminOrder.class, AdminOrdersByStatus.class,
				AdminOrderKeysByRegion.class, AdminOrderTotalsByStatus.class, AdminOrdersByCustomerRegion.class,
				AdminOrdersByRegionCollection.class, AdminMatch.class, AdminProvisionedOrder.class,
				AdminProvisionedOrdersByStatus.class, AdminProvisionedOrdersByRegion.class));
		mappingContext.afterPropertiesSet();
		MappingDynamoDbConverter converter = new MappingDynamoDbConverter(mappingContext);
		converter.afterPropertiesSet();

		admin = new DynamoDbAdminTemplate(client, converter);
		admin.setWaiterOverrideConfiguration(WaiterOverrideConfiguration.builder().maxAttempts(80)
				.backoffStrategy(attempt -> Duration.ofMillis(250)).build());
		deleteAll();
	}

	@AfterEach
	void tearDown() {
		deleteAll();
	}

	private void deleteAll() {
		admin.deleteTable(true, ORDERS);
		admin.deleteTable(true, MATCHES);
		admin.deleteTable(true, RENAMED);
		admin.deleteTable(true, PROVISIONED);
	}

	private static AdminOrder order(String customerId, String orderId, String status, String region, long total) {
		AdminOrder order = new AdminOrder();
		order.customerId = customerId;
		order.orderId = orderId;
		order.status = status;
		order.region = region;
		order.total = total;
		return order;
	}

	@Nested
	@DisplayName("Lifecycle")
	class Lifecycle {

		@Test
		@DisplayName("creates an ACTIVE table that the template can write to and read from")
		void createReadWrite() {
			assertFalse(admin.tableExists(ORDERS));
			assertTrue(admin.getTableMetadata(ORDERS).isEmpty());

			admin.createTable(false, AdminOrder.class);

			TableDescription table = admin.getTableMetadata(ORDERS).orElseThrow();
			assertEquals(TableStatus.ACTIVE, table.tableStatus());
			assertEquals(List.of("customerId", "orderId"),
					table.keySchema().stream().map(KeySchemaElement::attributeName).toList());

			admin.save(order("c1", "ORDER#1", "OPEN", "EU", 10));
			assertNotNull(admin.findById("c1", "ORDER#1", AdminOrder.class));
		}

		@Test
		@DisplayName("ifNotExists makes a second create a no-op, and a create without it fails")
		void createTwice() {
			admin.createTable(false, AdminOrder.class);

			admin.createTable(true, AdminOrder.class);
			assertThrows(DataAccessException.class, () -> admin.createTable(false, AdminOrder.class));
		}

		@Test
		@DisplayName("deletes the table, ifExists ignores a missing table, and a delete without it fails")
		void delete() {
			admin.createTable(false, AdminOrder.class);

			admin.deleteTable(AdminOrder.class);
			assertFalse(admin.tableExists(ORDERS));

			admin.deleteTable(true, ORDERS);
			assertThrows(DataAccessException.class, () -> admin.deleteTable(ORDERS));
		}

		@Test
		@DisplayName("creates the sk sort key of a @SortKeyTemplate table")
		void sortKeyTemplate() {
			admin.createTable(false, AdminMatch.class);

			assertEquals(List.of("tournamentId", "sk"), admin.getTableMetadata(MATCHES).orElseThrow().keySchema()
					.stream().map(KeySchemaElement::attributeName).toList());
		}
	}

	@Nested
	@DisplayName("Indexes")
	class Indexes {

		@Test
		@DisplayName("creates GSIs and LSIs with the projection declared on each view")
		void indexesAndProjections() {
			admin.createTable(false, AdminOrder.class);

			TableDescription table = admin.getTableMetadata(ORDERS).orElseThrow();
			Map<String, GlobalSecondaryIndexDescription> globalIndexes = table.globalSecondaryIndexes().stream()
					.collect(Collectors.toMap(GlobalSecondaryIndexDescription::indexName, Function.identity()));
			assertEquals(Set.of("by_status", "keys_by_region", "totals_by_status"), globalIndexes.keySet());
			assertEquals(ProjectionType.ALL, globalIndexes.get("by_status").projection().projectionType());
			assertEquals(ProjectionType.KEYS_ONLY, globalIndexes.get("keys_by_region").projection().projectionType());
			assertEquals(ProjectionType.INCLUDE, globalIndexes.get("totals_by_status").projection().projectionType());
			assertEquals(List.of("total"), globalIndexes.get("totals_by_status").projection().nonKeyAttributes());

			LocalSecondaryIndexDescription localIndex = table.localSecondaryIndexes().get(0);
			assertEquals("by_customer_region", localIndex.indexName());
			assertEquals(List.of("customerId", "region"),
					localIndex.keySchema().stream().map(KeySchemaElement::attributeName).toList());
		}

		@Test
		@DisplayName("queries a KEYS_ONLY index through its view and gets only projected attributes")
		void queryKeysOnlyView() {
			admin.createTable(false, AdminOrder.class);
			admin.save(order("c1", "ORDER#1", "OPEN", "EU", 10));

			List<AdminOrderKeysByRegion> result = admin.query(AdminOrderKeysByRegion.class, "keys_by_region")
					.partition("region", "EU").execute().getEntity();

			assertEquals(1, result.size());
			assertEquals("ORDER#1", result.get(0).orderId);
			assertEquals("c1", result.get(0).customerId);
			assertNull(result.get(0).status);
		}

		@Test
		@DisplayName("queries an INCLUDE index through its view and gets the included attribute")
		void queryIncludeView() {
			admin.createTable(false, AdminOrder.class);
			admin.save(order("c1", "ORDER#1", "OPEN", "EU", 10));

			List<AdminOrderTotalsByStatus> result = admin.query(AdminOrderTotalsByStatus.class, "totals_by_status")
					.partition("status", "OPEN").execute().getEntity();

			assertEquals(1, result.size());
			assertEquals(10, result.get(0).total);
			assertNull(result.get(0).region);
		}

		@Test
		@DisplayName("an @ItemCollectionView reads a KEYS_ONLY index declared by a @SecondaryIndex view")
		void itemCollectionOnKeysOnlyIndex() {
			admin.createTable(false, AdminOrder.class);
			admin.save(order("c1", "ORDER#1", "OPEN", "EU", 10));
			admin.save(order("c2", "ORDER#2", "SHIPPED", "EU", 20));

			AdminOrdersByRegionCollection collection = admin.queryItemCollection(AdminOrdersByRegionCollection.class,
					DynamoDbQueryRequest.request().withKeyConditionExpression("#r = :r")
							.withExpressionAttributeNames(Map.of("#r", "region"))
							.withExpressionAttributeValues(Map.of(":r", "EU")).build(),
					null).getEntity();

			assertEquals(List.of("ORDER#1", "ORDER#2"), collection.orders.stream().map(row -> row.orderId).toList());
			assertNull(collection.orders.get(0).status);
		}
	}

	@Nested
	@DisplayName("Billing")
	class Billing {

		@Test
		@DisplayName("creates a PROVISIONED table whose GSIs use the table's or their own capacity")
		void provisionedTable() {
			admin.createTable(false, AdminProvisionedOrder.class);

			TableDescription table = admin.getTableMetadata(PROVISIONED).orElseThrow();
			if (table.billingModeSummary() != null) {
				assertEquals(BillingMode.PROVISIONED, table.billingModeSummary().billingMode());
			}
			assertEquals(5L, table.provisionedThroughput().readCapacityUnits());
			assertEquals(5L, table.provisionedThroughput().writeCapacityUnits());
			Map<String, GlobalSecondaryIndexDescription> globalIndexes = table.globalSecondaryIndexes().stream()
					.collect(Collectors.toMap(GlobalSecondaryIndexDescription::indexName, Function.identity()));
			assertEquals(5L, globalIndexes.get("p_by_status").provisionedThroughput().readCapacityUnits());
			assertEquals(2L, globalIndexes.get("p_by_region").provisionedThroughput().readCapacityUnits());
			assertEquals(3L, globalIndexes.get("p_by_region").provisionedThroughput().writeCapacityUnits());
		}
	}

	@Nested
	@DisplayName("Customizer")
	class Customizer {

		@Test
		@DisplayName("applies settings the mapping cannot express")
		void appliesCustomization() {
			admin.createTable(false, AdminMatch.class, request -> request.billingMode(BillingMode.PROVISIONED)
					.provisionedThroughput(throughput -> throughput.readCapacityUnits(5L).writeCapacityUnits(5L)));

			assertEquals(5L, admin.getTableMetadata(MATCHES).orElseThrow().provisionedThroughput().readCapacityUnits());
		}

		@Test
		@DisplayName("rejects a customizer that renames the table")
		void rejectsRename() {
			InvalidDataAccessApiUsageException ex = assertThrows(InvalidDataAccessApiUsageException.class,
					() -> admin.createTable(false, AdminMatch.class, request -> request.tableName(RENAMED)));

			assertTrue(ex.getMessage().contains(RENAMED), ex.getMessage());
			assertFalse(admin.tableExists(RENAMED));
		}
	}

	@Table(ORDERS)
	static class AdminOrder {
		@PartitionKey
		String customerId;
		@SortKey
		String orderId;
		String status;
		String region;
		long total;
	}

	@SecondaryIndex(name = "by_status", tableName = ORDERS)
	static class AdminOrdersByStatus {
		@PartitionKey
		@Column("status")
		String status;
		@SortKey
		@Column("orderId")
		String orderId;
	}

	@SecondaryIndex(name = "keys_by_region", tableName = ORDERS, projection = IndexProjection.KEYS_ONLY)
	static class AdminOrderKeysByRegion {
		@PartitionKey
		@Column("region")
		String region;
		@SortKey
		@Column("orderId")
		String orderId;
		@Column("customerId")
		String customerId;
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "totals_by_status", tableName = ORDERS, projection = IndexProjection.INCLUDE, nonKeyAttributes = "total")
	static class AdminOrderTotalsByStatus {
		@PartitionKey
		@Column("status")
		String status;
		@Column("total")
		long total;
		@Column("region")
		String region;
	}

	@SecondaryIndex(name = "by_customer_region", tableName = ORDERS, type = IndexType.LOCAL)
	static class AdminOrdersByCustomerRegion {
		@PartitionKey
		@Column("customerId")
		String customerId;
		@SortKey
		@Column("region")
		String region;
	}

	@ItemCollectionView(tableName = ORDERS, indexName = "keys_by_region", partitionKey = "region", sortKey = "orderId")
	static class AdminOrdersByRegionCollection {
		@ItemCollectionMember(startsWith = "ORDER#")
		List<AdminOrderKeyRow> orders;
	}

	static class AdminOrderKeyRow {
		@PartitionKey
		@Column("region")
		String region;
		@SortKey
		@Column("orderId")
		String orderId;
		@Column("status")
		String status;
	}

	@Table(MATCHES)
	@SortKeyTemplate("MATCH#{year}")
	static class AdminMatch {
		@PartitionKey
		String tournamentId;
		int year;
	}

	@Table(tableName = PROVISIONED, billingMode = TableBillingMode.PROVISIONED, readCapacityUnits = 5, writeCapacityUnits = 5)
	static class AdminProvisionedOrder {
		@PartitionKey
		String customerId;
		@SortKey
		String orderId;
		String status;
		String region;
	}

	@SecondaryIndex(name = "p_by_status", tableName = PROVISIONED)
	static class AdminProvisionedOrdersByStatus {
		@PartitionKey
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "p_by_region", tableName = PROVISIONED, readCapacityUnits = 2, writeCapacityUnits = 3)
	static class AdminProvisionedOrdersByRegion {
		@PartitionKey
		@Column("region")
		String region;
	}
}
