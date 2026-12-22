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
 * Kind of DynamoDB secondary index a {@link SecondaryIndex} view maps to.
 *
 * @author Matej Nedic
 * @since 1.1.0
 */
public enum IndexType {

	/**
	 * Global secondary index: its own partition key, 1-4 partition and 0-4 sort key attributes, eventually consistent
	 * reads only, and can be added to an existing table.
	 */
	GLOBAL,

	/**
	 * Local secondary index: the base table's partition key plus exactly one alternate sort key. It can only be created
	 * together with the table, and the table must have a sort key.
	 */
	LOCAL
}
