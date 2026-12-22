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
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.util.Assert;
import software.amazon.awssdk.core.waiters.WaiterOverrideConfiguration;
import software.amazon.awssdk.core.waiters.WaiterResponse;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.DeleteTableRequest;
import software.amazon.awssdk.services.dynamodb.model.DescribeTableRequest;
import software.amazon.awssdk.services.dynamodb.model.DescribeTableResponse;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.ResourceNotFoundException;
import software.amazon.awssdk.services.dynamodb.model.TableDescription;
import software.amazon.awssdk.services.dynamodb.model.TableStatus;
import software.amazon.awssdk.services.dynamodb.waiters.DynamoDbWaiter;

/**
 * Default implementation of {@link DynamoDbAdminOperations}.
 * <p>
 * {@code CreateTable} and {@code DeleteTable} are asynchronous in DynamoDB. This template polls with the SDK
 * {@link DynamoDbWaiter} until the table is {@code ACTIVE} or gone. Use
 * {@link #setWaiterOverrideConfiguration(WaiterOverrideConfiguration)} to change the polling interval or the number of
 * attempts.
 *
 * @author Matej Nedic
 * @since 1.1.0
 */
public class DynamoDbAdminTemplate extends DynamoDbTemplate implements DynamoDbAdminOperations {

	protected static final boolean DEFAULT_DELETE_TABLE_IF_EXISTS = false;

	private final DynamoDbSchemaFactory schemaFactory;

	private @Nullable WaiterOverrideConfiguration waiterOverrideConfiguration;

	/**
	 * Creates an admin template.
	 * @param dynamoDbClient AWS SDK client
	 * @param converter entity converter
	 */
	public DynamoDbAdminTemplate(DynamoDbClient dynamoDbClient, DynamoDbConverter converter) {
		super(dynamoDbClient, converter);
		this.schemaFactory = new DynamoDbSchemaFactory(converter);
	}

	/**
	 * Overrides the SDK waiter defaults used while waiting for table creation and deletion.
	 * @param waiterOverrideConfiguration waiter settings, or {@code null} for the SDK defaults
	 */
	public void setWaiterOverrideConfiguration(@Nullable WaiterOverrideConfiguration waiterOverrideConfiguration) {
		this.waiterOverrideConfiguration = waiterOverrideConfiguration;
	}

	@Override
	public DynamoDbSchemaFactory getSchemaFactory() {
		return this.schemaFactory;
	}

	@Override
	public void createTable(boolean ifNotExists, String tableName, Class<?> entityClass,
			Consumer<CreateTableRequest.Builder> customizer) {

		Assert.hasText(tableName, "Table name must not be empty");
		Assert.notNull(entityClass, "Entity class must not be null");
		Assert.notNull(customizer, "Customizer must not be null");

		if (ifNotExists) {
			Optional<TableDescription> existing = getTableMetadata(tableName);
			if (existing.isPresent()) {
				TableStatus status = existing.get().tableStatus();
				if (status == TableStatus.CREATING) {
					waitUntilTableExists(tableName);
					return;
				}
				if (status != TableStatus.DELETING) {
					return;
				}
				waitUntilTableNotExists(tableName);
			}
		}

		DynamoDbPersistentEntity<?> entity = getConverter().getMappingContext()
				.getRequiredPersistentEntity(entityClass);
		CreateTableRequest.Builder builder = this.schemaFactory.getCreateTableRequestFor(entity, tableName);
		customizer.accept(builder);
		CreateTableRequest request = builder.build();
		if (!tableName.equals(request.tableName())) {
			throw new InvalidDataAccessApiUsageException(String.format(
					"The createTable customizer changed the table name from '%s' to '%s'; pass the table name to "
							+ "createTable instead",
					tableName, request.tableName()));
		}

		try {
			getCurrentDynamoDbClient().createTable(request);
		}
		catch (ResourceInUseException alreadyExists) {
			if (!ifNotExists) {
				throw translateOrWrap("createTable", alreadyExists);
			}
		}
		catch (RuntimeException ex) {
			throw translateOrWrap("createTable", ex);
		}

		waitUntilTableExists(tableName);
	}

	@Override
	public void deleteTable(Class<?> entityClass) {
		deleteTable(getTableName(entityClass));
	}

	@Override
	public void deleteTable(String tableName) {
		deleteTable(DEFAULT_DELETE_TABLE_IF_EXISTS, tableName);
	}

	@Override
	public void deleteTable(boolean ifExists, String tableName) {

		Assert.hasText(tableName, "Table name must not be empty");

		DeleteTableRequest request = DeleteTableRequest.builder().tableName(tableName).build();
		try {
			getCurrentDynamoDbClient().deleteTable(request);
		}
		catch (ResourceNotFoundException notFound) {
			if (ifExists) {
				return;
			}
			throw translateOrWrap("deleteTable", notFound);
		}
		catch (RuntimeException ex) {
			throw translateOrWrap("deleteTable", ex);
		}

		waitUntilTableNotExists(tableName);
	}

	@Override
	public Optional<TableDescription> getTableMetadata(String tableName) {

		Assert.hasText(tableName, "Table name must not be empty");

		DescribeTableRequest request = DescribeTableRequest.builder().tableName(tableName).build();
		try {
			return Optional.ofNullable(getCurrentDynamoDbClient().describeTable(request).table());
		}
		catch (ResourceNotFoundException notFound) {
			return Optional.empty();
		}
		catch (RuntimeException ex) {
			throw translateOrWrap("describeTable", ex);
		}
	}

	private void waitUntilTableExists(String tableName) {
		awaitTable("waitUntilTableExists", tableName, waiter -> {
			DescribeTableRequest request = DescribeTableRequest.builder().tableName(tableName).build();
			return this.waiterOverrideConfiguration != null
					? waiter.waitUntilTableExists(request, this.waiterOverrideConfiguration)
					: waiter.waitUntilTableExists(request);
		});
	}

	private void waitUntilTableNotExists(String tableName) {
		awaitTable("waitUntilTableNotExists", tableName, waiter -> {
			DescribeTableRequest request = DescribeTableRequest.builder().tableName(tableName).build();
			return this.waiterOverrideConfiguration != null
					? waiter.waitUntilTableNotExists(request, this.waiterOverrideConfiguration)
					: waiter.waitUntilTableNotExists(request);
		});
	}

	private void awaitTable(String task, String tableName,
			Function<DynamoDbWaiter, WaiterResponse<DescribeTableResponse>> waitAction) {
		WaiterResponse<DescribeTableResponse> response;
		try (DynamoDbWaiter waiter = DynamoDbWaiter.builder().client(getCurrentDynamoDbClient()).build()) {
			response = waitAction.apply(waiter);
		}
		catch (RuntimeException ex) {
			throw translateOrWrap(task + "(" + tableName + ")", ex);
		}
		Optional<Throwable> failure = response.matched().exception();
		if (failure.isPresent()) {
			Throwable cause = failure.get();
			if (cause instanceof ResourceNotFoundException && task.equals("waitUntilTableNotExists")) {
				return;
			}
			if (cause instanceof RuntimeException runtime) {
				throw translateOrWrap(task + "(" + tableName + ")", runtime);
			}
			throw new DataAccessResourceFailureException(task + "(" + tableName + ") failed", cause);
		}
	}

	private DataAccessException translateOrWrap(String task, RuntimeException ex) {
		if (ex instanceof DataAccessException dataAccessException) {
			return dataAccessException;
		}
		DataAccessException translated = translate(task, null, ex);
		return translated != null ? translated : new DataAccessResourceFailureException(task + " failed", ex);
	}
}
