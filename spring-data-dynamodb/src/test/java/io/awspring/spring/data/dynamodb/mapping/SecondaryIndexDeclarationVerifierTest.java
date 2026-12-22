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
package io.awspring.spring.data.dynamodb.mapping;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.awspring.spring.data.dynamodb.core.mapping.Column;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbMappingContext;
import io.awspring.spring.data.dynamodb.core.mapping.IndexProjection;
import io.awspring.spring.data.dynamodb.core.mapping.IndexType;
import io.awspring.spring.data.dynamodb.core.mapping.PartitionKey;
import io.awspring.spring.data.dynamodb.core.mapping.SecondaryIndex;
import io.awspring.spring.data.dynamodb.core.mapping.SortKey;
import io.awspring.spring.data.dynamodb.core.mapping.Table;
import io.awspring.spring.data.dynamodb.core.mapping.TableBillingMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.data.mapping.MappingException;

@DisplayName("@Table billing and @SecondaryIndex type, projection and capacity are verified at bootstrap")
class SecondaryIndexDeclarationVerifierTest {

	private static String verificationMessages(Class<?> type) {
		MappingException ex = assertThrows(MappingException.class,
				() -> new DynamoDbMappingContext().getRequiredPersistentEntity(type));
		StringBuilder messages = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			messages.append(cause.getMessage()).append('\n');
		}
		return messages.toString();
	}

	@Nested
	@DisplayName("LOCAL index type")
	class LocalType {

		@Test
		@DisplayName("accepts one partition key and one sort key")
		void acceptsValidLocalView() {
			assertDoesNotThrow(() -> new DynamoDbMappingContext().getRequiredPersistentEntity(ValidLocal.class));
		}

		@Test
		@DisplayName("rejects more than one sort key")
		void rejectsTwoSortKeys() {
			String messages = verificationMessages(LocalWithTwoSortKeys.class);

			assertTrue(messages.contains("is a LOCAL @SecondaryIndex view and must declare exactly one @PartitionKey"),
					messages);
		}

		@Test
		@DisplayName("rejects a missing sort key")
		void rejectsMissingSortKey() {
			String messages = verificationMessages(LocalWithoutSortKey.class);

			assertTrue(messages.contains("found 1 partition and 0 sort key attributes"), messages);
		}
	}

	@Nested
	@DisplayName("Projection")
	class Projection {

		@Test
		@DisplayName("accepts INCLUDE with non-key attributes and KEYS_ONLY without them")
		void acceptsValidProjections() {
			DynamoDbMappingContext context = new DynamoDbMappingContext();

			assertDoesNotThrow(() -> context.getRequiredPersistentEntity(ValidInclude.class));
			assertDoesNotThrow(() -> context.getRequiredPersistentEntity(ValidKeysOnly.class));
		}

		@Test
		@DisplayName("rejects INCLUDE without non-key attributes")
		void rejectsIncludeWithoutAttributes() {
			String messages = verificationMessages(IncludeWithoutAttributes.class);

			assertTrue(messages.contains("must list at least one nonKeyAttributes entry"), messages);
		}

		@Test
		@DisplayName("rejects non-key attributes without INCLUDE")
		void rejectsAttributesWithoutInclude() {
			String messages = verificationMessages(AttributesWithAllProjection.class);

			assertTrue(messages.contains("nonKeyAttributes are only allowed with projection INCLUDE"), messages);
		}

		@Test
		@DisplayName("rejects blank and duplicate non-key attributes")
		void rejectsBlankAndDuplicateAttributes() {
			String messages = verificationMessages(IncludeWithBadAttributes.class);

			assertTrue(messages.contains("declares a blank nonKeyAttributes entry"), messages);
			assertTrue(messages.contains("declares nonKeyAttributes entry 'total' more than once"), messages);
		}
	}

	@Nested
	@DisplayName("Billing and capacity")
	class Capacity {

		@Test
		@DisplayName("accepts PROVISIONED with capacity and GSI capacity")
		void acceptsValidCapacity() {
			DynamoDbMappingContext context = new DynamoDbMappingContext();

			assertDoesNotThrow(() -> context.getRequiredPersistentEntity(ValidProvisionedTable.class));
			assertDoesNotThrow(() -> context.getRequiredPersistentEntity(ValidIndexCapacity.class));
		}

		@Test
		@DisplayName("rejects PROVISIONED without capacity units")
		void rejectsProvisionedWithoutCapacity() {
			String messages = verificationMessages(ProvisionedWithoutCapacity.class);

			assertTrue(messages.contains("uses billingMode PROVISIONED and must declare readCapacityUnits"), messages);
		}

		@Test
		@DisplayName("rejects capacity units without PROVISIONED")
		void rejectsCapacityWithoutProvisioned() {
			String messages = verificationMessages(CapacityWithoutProvisioned.class);

			assertTrue(messages.contains("capacity units are only allowed with billingMode PROVISIONED"), messages);
		}

		@Test
		@DisplayName("rejects capacity units on a LOCAL view")
		void rejectsLocalCapacity() {
			String messages = verificationMessages(LocalWithCapacity.class);

			assertTrue(messages.contains("a local secondary index uses the table's capacity"), messages);
		}

		@Test
		@DisplayName("rejects a GSI view that declares only one of read and write capacity")
		void rejectsPartialIndexCapacity() {
			String messages = verificationMessages(PartialIndexCapacity.class);

			assertTrue(messages.contains("must declare both readCapacityUnits and writeCapacityUnits"), messages);
		}
	}

	@Table(tableName = "valid_provisioned", billingMode = TableBillingMode.PROVISIONED, readCapacityUnits = 5, writeCapacityUnits = 5)
	static class ValidProvisionedTable {
		@PartitionKey
		String id;
	}

	@Table(tableName = "provisioned_no_capacity", billingMode = TableBillingMode.PROVISIONED)
	static class ProvisionedWithoutCapacity {
		@PartitionKey
		String id;
	}

	@Table(tableName = "capacity_unset", readCapacityUnits = 5, writeCapacityUnits = 5)
	static class CapacityWithoutProvisioned {
		@PartitionKey
		String id;
	}

	@SecondaryIndex(name = "valid_capacity", tableName = "orders", readCapacityUnits = 2, writeCapacityUnits = 2)
	static class ValidIndexCapacity {
		@PartitionKey
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "local_capacity", tableName = "orders", type = IndexType.LOCAL, readCapacityUnits = 2, writeCapacityUnits = 2)
	static class LocalWithCapacity {
		@PartitionKey
		@Column("customerId")
		String customerId;
		@SortKey
		@Column("region")
		String region;
	}

	@SecondaryIndex(name = "partial_capacity", tableName = "orders", readCapacityUnits = 2)
	static class PartialIndexCapacity {
		@PartitionKey
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "valid_local", tableName = "orders", type = IndexType.LOCAL)
	static class ValidLocal {
		@PartitionKey
		@Column("customerId")
		String customerId;
		@SortKey
		@Column("region")
		String region;
	}

	@SecondaryIndex(name = "local_two_sort_keys", tableName = "orders", type = IndexType.LOCAL)
	static class LocalWithTwoSortKeys {
		@PartitionKey
		@Column("customerId")
		String customerId;
		@SortKey(order = 0)
		@Column("region")
		String region;
		@SortKey(order = 1)
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "local_no_sort_key", tableName = "orders", type = IndexType.LOCAL)
	static class LocalWithoutSortKey {
		@PartitionKey
		@Column("customerId")
		String customerId;
	}

	@SecondaryIndex(name = "valid_include", tableName = "orders", projection = IndexProjection.INCLUDE, nonKeyAttributes = "total")
	static class ValidInclude {
		@PartitionKey
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "valid_keys_only", tableName = "orders", projection = IndexProjection.KEYS_ONLY)
	static class ValidKeysOnly {
		@PartitionKey
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "include_empty", tableName = "orders", projection = IndexProjection.INCLUDE)
	static class IncludeWithoutAttributes {
		@PartitionKey
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "all_with_attributes", tableName = "orders", nonKeyAttributes = "total")
	static class AttributesWithAllProjection {
		@PartitionKey
		@Column("status")
		String status;
	}

	@SecondaryIndex(name = "include_bad", tableName = "orders", projection = IndexProjection.INCLUDE, nonKeyAttributes = {
			"total", " ", "total" })
	static class IncludeWithBadAttributes {
		@PartitionKey
		@Column("status")
		String status;
	}
}
