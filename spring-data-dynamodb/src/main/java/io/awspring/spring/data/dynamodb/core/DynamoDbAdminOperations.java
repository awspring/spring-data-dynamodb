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

import java.util.Optional;
import java.util.function.Consumer;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.TableDescription;

/**
 * Operations for managing DynamoDB tables derived from mapped entities.
 * <p>
 * Table creation and deletion block until DynamoDB reports the table {@code ACTIVE} or deleted, so the table is usable
 * as soon as the call returns.
 *
 * @author Matej Nedic
 * @since 1.1.0
 * @see DynamoDbSchemaFactory
 */
public interface DynamoDbAdminOperations extends DynamoDbOperations {

	/**
	 * @return the schema factory that derives {@code CreateTable} requests from entities
	 */
	DynamoDbSchemaFactory getSchemaFactory();

	/**
	 * Creates the table for {@code entityClass}, including a global or local secondary index for every
	 * {@code @SecondaryIndex} view mapped to the same table.
	 * @param ifNotExists if {@code true}, do nothing when the table already exists
	 * @param entityClass a {@code @Table} entity class
	 */
	default void createTable(boolean ifNotExists, Class<?> entityClass) {
		createTable(ifNotExists, entityClass, builder -> {
		});
	}

	/**
	 * Creates the table for {@code entityClass} after applying {@code customizer} to the derived request. Use the
	 * customizer for settings the mapping cannot express, such as vector indexes, streams, or tags.
	 * @param ifNotExists if {@code true}, do nothing when the table already exists
	 * @param entityClass a {@code @Table} entity class
	 * @param customizer callback that adjusts the derived request
	 */
	default void createTable(boolean ifNotExists, Class<?> entityClass,
			Consumer<CreateTableRequest.Builder> customizer) {
		createTable(ifNotExists, getTableName(entityClass), entityClass, customizer);
	}

	/**
	 * Creates the named table with the key schema of {@code entityClass}.
	 * @param ifNotExists if {@code true}, do nothing when the table already exists
	 * @param tableName physical table name
	 * @param entityClass a {@code @Table} entity class
	 * @param customizer callback that adjusts the derived request
	 */
	void createTable(boolean ifNotExists, String tableName, Class<?> entityClass,
			Consumer<CreateTableRequest.Builder> customizer);

	/**
	 * Deletes the table mapped by {@code entityClass}.
	 * @param entityClass a mapped entity class
	 */
	void deleteTable(Class<?> entityClass);

	/**
	 * Deletes the named table.
	 * @param tableName physical table name
	 * @see #deleteTable(boolean, String)
	 */
	void deleteTable(String tableName);

	/**
	 * Deletes the named table.
	 * @param ifExists if {@code true}, do nothing when the table does not exist
	 * @param tableName physical table name
	 */
	void deleteTable(boolean ifExists, String tableName);

	/**
	 * @param tableName physical table name
	 * @return {@code true} if the table exists in any status
	 */
	default boolean tableExists(String tableName) {
		return getTableMetadata(tableName).isPresent();
	}

	/**
	 * Looks up the table description returned by {@code DescribeTable}.
	 * @param tableName physical table name
	 * @return the table description, or empty if the table does not exist
	 */
	Optional<TableDescription> getTableMetadata(String tableName);
}
