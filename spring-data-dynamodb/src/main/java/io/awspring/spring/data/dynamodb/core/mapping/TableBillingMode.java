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

/**
 * Capacity mode of a DynamoDB table, declared on {@link Table}.
 *
 * @author Matej Nedic
 * @since 1.1.0
 */
public enum TableBillingMode {

	/**
	 * Not declared on this entity. The table uses the mode another {@code @Table} entity on the same table declares, or
	 * {@link #PAY_PER_REQUEST} when none does.
	 */
	UNSET,

	/**
	 * On-demand capacity: the table and its indexes are billed per request and declare no capacity units.
	 */
	PAY_PER_REQUEST,

	/**
	 * Provisioned capacity: the table declares read and write capacity units, and each global secondary index declares
	 * its own or uses the table's.
	 */
	PROVISIONED
}
