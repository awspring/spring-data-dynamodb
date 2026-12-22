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

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedType;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationContextAware;
import org.springframework.data.mapping.PersistentProperty;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

/**
 * @author Matej Nedic
 * @since 1.0.0
 */
public interface DynamoDbPersistentProperty
		extends PersistentProperty<DynamoDbPersistentProperty>, ApplicationContextAware {

	@Nullable
	String getColumnName();

	List<KeyRole> getKeyRoles();

	@Nullable
	AnnotatedType findAnnotatedType(Class<? extends Annotation> annotationType);

	boolean isSpecialType();

	@Nullable
	Class<?> getTypeOfProperty();

	@Nullable
	String startsWith();

	@Nullable
	String endsWith();

	@Nullable
	Pattern regexPattern();

	boolean serializeAsNestedMap();

	boolean isDerived();

	boolean isItemCollectionMember();

	@Nullable
	ItemCollectionMember getItemCollectionMember();

	/**
	 * @return the explicitly declared physical scalar type of this key property, or {@code null} when it should be
	 * inferred
	 * @since 1.1.0
	 */
	@Nullable
	default ScalarAttributeType getKeyScalarType() {
		KeyScalarType annotation = findAnnotation(KeyScalarType.class);
		return annotation != null ? annotation.value() : null;
	}

	boolean isVectorIndexed();

	@Nullable
	VectorIndexMetadata getVectorIndex();

	boolean isScore();
}
