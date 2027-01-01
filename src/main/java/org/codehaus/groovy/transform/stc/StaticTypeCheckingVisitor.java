/*
 *  Licensed to the Apache Software Foundation (ASF) under one
 *  or more contributor license agreements.  See the NOTICE file
 *  distributed with this work for additional information
 *  regarding copyright ownership.  The ASF licenses this file
 *  to you under the Apache License, Version 2.0 (the
 *  "License"); you may not use this file except in compliance
 *  with the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package org.codehaus.groovy.transform.stc;

import groovy.lang.Closure;
import groovy.lang.DelegatesTo;
import groovy.lang.IntRange;
import groovy.lang.Tuple2;
import groovy.transform.NamedParam;
import groovy.transform.NamedParams;
import groovy.transform.TypeChecked;
import groovy.transform.TypeCheckingMode;
import groovy.transform.stc.ClosureParams;
import groovy.transform.stc.ClosureSignatureConflictResolver;
import groovy.transform.stc.ClosureSignatureHint;
import org.apache.groovy.ast.pattern.MatchPattern;
import org.apache.groovy.ast.pattern.MatchPattern.BindingPattern;
import org.apache.groovy.ast.pattern.MatchPattern.ListPattern;
import org.apache.groovy.ast.pattern.MatchPattern.MapPattern;
import org.apache.groovy.ast.pattern.MatchPattern.RecordPattern;
import org.apache.groovy.runtime.async.AsyncSupport;
import org.apache.groovy.transform.copywith.CopyWithRecorder;
import org.apache.groovy.util.SystemUtil;
import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotatedNode;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassCodeVisitorSupport;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.CodeVisitorSupport;
import org.codehaus.groovy.ast.ConstructorNode;
import org.codehaus.groovy.ast.DynamicVariable;
import org.codehaus.groovy.ast.EnumConstantClassNode;
import org.codehaus.groovy.ast.FieldNode;
import org.codehaus.groovy.ast.GenericsType;
import org.codehaus.groovy.ast.GenericsType.GenericsTypeName;
import org.codehaus.groovy.ast.GroovyCodeVisitor;
import org.codehaus.groovy.ast.InnerClassNode;
import org.codehaus.groovy.ast.IntersectionTypeClassNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.MultipleAssignmentMetadata;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.PropertyNode;
import org.codehaus.groovy.ast.RecordComponentNode;
import org.codehaus.groovy.ast.Variable;
import org.codehaus.groovy.ast.expr.AnnotationConstantExpression;
import org.codehaus.groovy.ast.expr.ArgumentListExpression;
import org.codehaus.groovy.ast.expr.ArrayExpression;
import org.codehaus.groovy.ast.expr.AttributeExpression;
import org.codehaus.groovy.ast.expr.BinaryExpression;
import org.codehaus.groovy.ast.expr.BitwiseNegationExpression;
import org.codehaus.groovy.ast.expr.BooleanExpression;
import org.codehaus.groovy.ast.expr.CastExpression;
import org.codehaus.groovy.ast.expr.ClassExpression;
import org.codehaus.groovy.ast.expr.ClosureExpression;
import org.codehaus.groovy.ast.expr.ClosureListExpression;
import org.codehaus.groovy.ast.expr.ConstantExpression;
import org.codehaus.groovy.ast.expr.ConstructorCallExpression;
import org.codehaus.groovy.ast.expr.DeclarationExpression;
import org.codehaus.groovy.ast.expr.ElvisOperatorExpression;
import org.codehaus.groovy.ast.expr.EmptyExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.ExpressionTransformer;
import org.codehaus.groovy.ast.expr.FieldExpression;
import org.codehaus.groovy.ast.expr.LambdaExpression;
import org.codehaus.groovy.ast.expr.ListExpression;
import org.codehaus.groovy.ast.expr.MapEntryExpression;
import org.codehaus.groovy.ast.expr.MapExpression;
import org.codehaus.groovy.ast.expr.MethodCall;
import org.codehaus.groovy.ast.expr.MethodCallExpression;
import org.codehaus.groovy.ast.expr.MethodPointerExpression;
import org.codehaus.groovy.ast.expr.MethodReferenceExpression;
import org.codehaus.groovy.ast.expr.NotExpression;
import org.codehaus.groovy.ast.expr.PatternExpression;
import org.codehaus.groovy.ast.expr.PostfixExpression;
import org.codehaus.groovy.ast.expr.PrefixExpression;
import org.codehaus.groovy.ast.expr.PropertyExpression;
import org.codehaus.groovy.ast.expr.RangeExpression;
import org.codehaus.groovy.ast.expr.SpreadExpression;
import org.codehaus.groovy.ast.expr.SpreadMapExpression;
import org.codehaus.groovy.ast.expr.StaticMethodCallExpression;
import org.codehaus.groovy.ast.expr.SwitchExpression;
import org.codehaus.groovy.ast.expr.TernaryExpression;
import org.codehaus.groovy.ast.expr.TupleExpression;
import org.codehaus.groovy.ast.expr.UnaryMinusExpression;
import org.codehaus.groovy.ast.expr.UnaryPlusExpression;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.CaseStatement;
import org.codehaus.groovy.ast.stmt.CatchStatement;
import org.codehaus.groovy.ast.stmt.DoWhileStatement;
import org.codehaus.groovy.ast.stmt.EmptyStatement;
import org.codehaus.groovy.ast.stmt.ExpressionStatement;
import org.codehaus.groovy.ast.stmt.ForStatement;
import org.codehaus.groovy.ast.stmt.IfStatement;
import org.codehaus.groovy.ast.stmt.ReturnStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.ast.stmt.SwitchStatement;
import org.codehaus.groovy.ast.stmt.TryCatchStatement;
import org.codehaus.groovy.ast.stmt.WhileStatement;
import org.codehaus.groovy.ast.stmt.YieldStatement;
import org.codehaus.groovy.ast.tools.GeneralUtils;
import org.codehaus.groovy.ast.tools.GenericsUtils;
import org.codehaus.groovy.ast.tools.WideningCategories;
import org.codehaus.groovy.classgen.ReturnAdder;
import org.codehaus.groovy.classgen.asm.InvocationWriter;
import org.codehaus.groovy.control.CompilationFailedException;
import org.codehaus.groovy.control.CompilationUnit;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.ErrorCollector;
import org.codehaus.groovy.control.MultipleCompilationErrorsException;
import org.codehaus.groovy.control.ResolveVisitor;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.messages.Message;
import org.codehaus.groovy.control.messages.WarningMessage;
import org.codehaus.groovy.runtime.DefaultGroovyMethods;
import org.codehaus.groovy.syntax.SyntaxException;
import org.codehaus.groovy.syntax.Token;
import org.codehaus.groovy.syntax.TokenUtil;
import org.codehaus.groovy.transform.RecordTypeASTTransformation;
import org.codehaus.groovy.transform.SealedASTTransformation;
import org.codehaus.groovy.transform.StaticTypesTransformation;
import org.codehaus.groovy.transform.sc.StaticCompilationMetadataKeys;
import org.codehaus.groovy.transform.trait.TraitASTTransformation;
import org.codehaus.groovy.transform.trait.Traits;
import org.objectweb.asm.Opcodes;

import java.lang.reflect.Modifier;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Flow;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.apache.groovy.ast.tools.AnnotatedNodeUtils.isGenerated;
import static org.apache.groovy.ast.tools.ClassNodeUtils.getNestHost;
import static org.apache.groovy.ast.tools.ClassNodeUtils.hasNoEnclosingInstance;
import static org.apache.groovy.ast.tools.ExpressionUtils.isOuterSuperExpression;
import static org.apache.groovy.ast.tools.ExpressionUtils.isThisExpression;
import static org.apache.groovy.ast.tools.MethodNodeUtils.withDefaultArgumentMethods;
import static org.apache.groovy.ast.tools.SwitchExpressionUtils.enumConstantName;
import static org.apache.groovy.ast.tools.SwitchExpressionUtils.intConstant;
import static org.apache.groovy.ast.tools.SwitchExpressionUtils.isIntegralType;
import static org.apache.groovy.ast.tools.SwitchExpressionUtils.isOptimizedIntSwitch;
import static org.apache.groovy.ast.tools.SwitchExpressionUtils.stringConstant;
import static org.apache.groovy.ast.tools.SwitchExpressionUtils.unwrapEnumType;
import static org.apache.groovy.ast.tools.SwitchPatternUtils.getElementsVariable;
import static org.apache.groovy.ast.tools.SwitchPatternUtils.getSubjectVariable;
import static org.apache.groovy.ast.tools.SwitchPatternUtils.isPatternArm;
import static org.apache.groovy.util.BeanUtils.capitalize;
import static org.apache.groovy.util.BeanUtils.decapitalize;
import static org.codehaus.groovy.ast.ClassHelper.AUTOCLOSEABLE_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.BigDecimal_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.BigInteger_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.Byte_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.CLASS_Type;
import static org.codehaus.groovy.ast.ClassHelper.CLOSURE_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.Character_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.Double_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.Enum_Type;
import static org.codehaus.groovy.ast.ClassHelper.Float_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.Integer_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.Iterator_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.LIST_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.Long_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.MAP_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.METACLASS_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.Number_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.OBJECT_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.PATTERN_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.RANGE_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.SET_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.STREAM_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.STRING_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.Short_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.VOID_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.boolean_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.byte_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.char_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.double_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.dynamicType;
import static org.codehaus.groovy.ast.ClassHelper.findSAM;
import static org.codehaus.groovy.ast.ClassHelper.float_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.getNextSuperClass;
import static org.codehaus.groovy.ast.ClassHelper.getUnwrapper;
import static org.codehaus.groovy.ast.ClassHelper.getWrapper;
import static org.codehaus.groovy.ast.ClassHelper.int_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.isBigDecimalType;
import static org.codehaus.groovy.ast.ClassHelper.isBigIntegerType;
import static org.codehaus.groovy.ast.ClassHelper.isClassType;
import static org.codehaus.groovy.ast.ClassHelper.isDynamicTyped;
import static org.codehaus.groovy.ast.ClassHelper.isFunctionalInterface;
import static org.codehaus.groovy.ast.ClassHelper.isGStringType;
import static org.codehaus.groovy.ast.ClassHelper.isNumberType;
import static org.codehaus.groovy.ast.ClassHelper.isObjectType;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveBoolean;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveByte;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveChar;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveDouble;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveFloat;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveInt;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveLong;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveShort;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveType;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveVoid;
import static org.codehaus.groovy.ast.ClassHelper.isSAMType;
import static org.codehaus.groovy.ast.ClassHelper.isStringType;
import static org.codehaus.groovy.ast.ClassHelper.isWrapperBoolean;
import static org.codehaus.groovy.ast.ClassHelper.isWrapperByte;
import static org.codehaus.groovy.ast.ClassHelper.isWrapperCharacter;
import static org.codehaus.groovy.ast.ClassHelper.isWrapperDouble;
import static org.codehaus.groovy.ast.ClassHelper.isWrapperFloat;
import static org.codehaus.groovy.ast.ClassHelper.isWrapperInteger;
import static org.codehaus.groovy.ast.ClassHelper.isWrapperLong;
import static org.codehaus.groovy.ast.ClassHelper.isWrapperShort;
import static org.codehaus.groovy.ast.ClassHelper.long_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.makeWithoutCaching;
import static org.codehaus.groovy.ast.ClassHelper.short_TYPE;
import static org.codehaus.groovy.ast.tools.ClosureUtils.getParametersSafe;
import static org.codehaus.groovy.ast.tools.ClosureUtils.getResolveStrategyName;
import static org.codehaus.groovy.ast.tools.ClosureUtils.hasImplicitParameter;
import static org.codehaus.groovy.ast.tools.GeneralUtils.args;
import static org.codehaus.groovy.ast.tools.GeneralUtils.binX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.callX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.castX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.classX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.constX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ctorSuperX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ctorX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.defaultValueX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.getGetterName;
import static org.codehaus.groovy.ast.tools.GeneralUtils.getSetterName;
import static org.codehaus.groovy.ast.tools.GeneralUtils.inSamePackage;
import static org.codehaus.groovy.ast.tools.GeneralUtils.indexX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.isOrImplements;
import static org.codehaus.groovy.ast.tools.GeneralUtils.nullX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.propX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.thisPropX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.varX;
import static org.codehaus.groovy.ast.tools.ParameterUtils.isVargs;
import static org.codehaus.groovy.ast.tools.WideningCategories.isBigDecCategory;
import static org.codehaus.groovy.ast.tools.WideningCategories.isBigIntCategory;
import static org.codehaus.groovy.ast.tools.WideningCategories.isDouble;
import static org.codehaus.groovy.ast.tools.WideningCategories.isDoubleCategory;
import static org.codehaus.groovy.ast.tools.WideningCategories.isFloat;
import static org.codehaus.groovy.ast.tools.WideningCategories.isFloatingCategory;
import static org.codehaus.groovy.ast.tools.WideningCategories.isIntCategory;
import static org.codehaus.groovy.ast.tools.WideningCategories.isLongCategory;
import static org.codehaus.groovy.ast.tools.WideningCategories.isNumberCategory;
import static org.codehaus.groovy.ast.tools.WideningCategories.lowestUpperBound;
import static org.codehaus.groovy.runtime.ArrayGroovyMethods.asBoolean;
import static org.codehaus.groovy.runtime.ArrayGroovyMethods.init;
import static org.codehaus.groovy.runtime.ArrayGroovyMethods.last;
import static org.codehaus.groovy.syntax.Types.ASSIGN;
import static org.codehaus.groovy.syntax.Types.BITWISE_AND;
import static org.codehaus.groovy.syntax.Types.BITWISE_OR;
import static org.codehaus.groovy.syntax.Types.BITWISE_XOR;
import static org.codehaus.groovy.syntax.Types.COMPARE_EQUAL;
import static org.codehaus.groovy.syntax.Types.COMPARE_IDENTICAL;
import static org.codehaus.groovy.syntax.Types.COMPARE_NOT_EQUAL;
import static org.codehaus.groovy.syntax.Types.COMPARE_NOT_IDENTICAL;
import static org.codehaus.groovy.syntax.Types.COMPARE_NOT_IN;
import static org.codehaus.groovy.syntax.Types.COMPARE_NOT_INSTANCEOF;
import static org.codehaus.groovy.syntax.Types.COMPARE_TO;
import static org.codehaus.groovy.syntax.Types.DIVIDE;
import static org.codehaus.groovy.syntax.Types.DIVIDE_EQUAL;
import static org.codehaus.groovy.syntax.Types.ELVIS_EQUAL;
import static org.codehaus.groovy.syntax.Types.EQUAL;
import static org.codehaus.groovy.syntax.Types.FIND_REGEX;
import static org.codehaus.groovy.syntax.Types.INTDIV;
import static org.codehaus.groovy.syntax.Types.INTDIV_EQUAL;
import static org.codehaus.groovy.syntax.Types.KEYWORD_IN;
import static org.codehaus.groovy.syntax.Types.KEYWORD_INSTANCEOF;
import static org.codehaus.groovy.syntax.Types.LOGICAL_AND;
import static org.codehaus.groovy.syntax.Types.LOGICAL_OR;
import static org.codehaus.groovy.syntax.Types.MINUS_MINUS;
import static org.codehaus.groovy.syntax.Types.MOD;
import static org.codehaus.groovy.syntax.Types.MOD_EQUAL;
import static org.codehaus.groovy.syntax.Types.NULL_COALESCE_EQUAL;
import static org.codehaus.groovy.syntax.Types.PLUS_PLUS;
import static org.codehaus.groovy.syntax.Types.REMAINDER;
import static org.codehaus.groovy.syntax.Types.REMAINDER_EQUAL;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.ArrayList_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.Collection_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.LinkedHashMap_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.LinkedHashSet_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.Matcher_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.NUMBER_OPS;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.UNKNOWN_PARAMETER_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.applyGenericsConnections;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.applyGenericsContext;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.boundUnboundedWildcards;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.checkCompatibleAssignmentTypes;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.checkPossibleLossOfPrecision;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.chooseBestMethod;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.concreteArgumentContainsWildcard;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.typeVariableBoundEscapes;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.upperBoundEscapes;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.evaluateExpression;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.extractGenericsConnections;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.extractGenericsParameterMapOfThis;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.extractPlaceHolders;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.filterMethodsByVisibility;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.findDGMMethodsForClassNode;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.findEnclosingInstanceTypeWithMethod;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.findTargetVariable;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.fullyResolve;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.fullyResolveType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.getAssignOperationName;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.getCombinedBoundType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.getCombinedGenericsType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.getGenericsWithoutArray;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.getOperationName;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.implementsInterfaceOrIsSubclassOf;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isArrayOp;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isAssignableTo;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isAssignment;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isBeingCompiled;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isBitOperator;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isBoolIntrinsicOp;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isClassClassNodeWrappingConcreteType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isClosureCoercibleToSAM;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isCompareToBoolean;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isGStringOrGStringStringLUB;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isGenericsPlaceHolderOrArrayOf;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isInheritedPrivateMethod;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isReachableThroughSubclassInNest;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isOperationInGroup;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isParameterizedWithGStringOrGStringString;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isParameterizedWithString;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isPowerOperator;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isShiftOperation;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isTraitSelf;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isUnboundedWildcard;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isUsingGenericsOrIsArrayUsingGenerics;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isWildcardLeftHandSide;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.missesGenericsTypes;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.prettyPrintCapture;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.prettyPrintType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.prettyPrintTypeName;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.resolveClassNodeGenerics;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.toMethodParametersString;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.typeCheckMethodArgumentWithGenerics;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.typeVariableArgumentGetsWildcard;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.typeCheckMethodsWithGenerics;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.CLOSURE_ARGUMENTS;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.COMPOUND_ASSIGN_TARGET;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.DECLARATION_INFERRED_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.DELEGATION_METADATA;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.DIRECT_METHOD_CALL_TARGET;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.DYNAMIC_RESOLUTION;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.ENCLOSING_INSTANCE_OF_RECEIVER;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.IMPLICIT_RECEIVER;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.INFERRED_RETURN_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.INFERRED_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.LAMBDA_MARKERS;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.PARAMETER_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.PRIMARY_FUNCTIONAL_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.PV_FIELDS_ACCESS;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.PV_FIELDS_MUTATION;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.PV_METHODS_ACCESS;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.READONLY_PROPERTY;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.SUPER_MOP_METHOD_REQUIRED;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.TYPE;

/**
 * The main class code visitor responsible for static type checking. It will perform various inspections like checking
 * assignment types, type inference, ... Eventually, class nodes may be annotated with inferred type information.
 */
public class StaticTypeCheckingVisitor extends ClassCodeVisitorSupport {

    private static final boolean DEBUG_GENERATED_CODE = SystemUtil.getBooleanSafe("groovy.stc.debug");
    private static final AtomicLong UNIQUE_LONG = new AtomicLong();

    /** Metadata key used to store per-method error collectors. */
    protected static final Object ERROR_COLLECTOR = ErrorCollector.class;
    /** Shared empty method list. */
    protected static final List<MethodNode> EMPTY_METHODNODE_LIST = Collections.emptyList();
    /** Cached {@link TypeChecked} annotation type. */
    protected static final ClassNode TYPECHECKED_CLASSNODE = ClassHelper.make(TypeChecked.class);
    /** Type-checking annotations recognized by this visitor. */
    protected static final ClassNode[] TYPECHECKING_ANNOTATIONS = new ClassNode[]{TYPECHECKED_CLASSNODE};
    /** Cached {@link TypeChecked.TypeCheckingInfo} annotation type. */
    protected static final ClassNode TYPECHECKING_INFO_NODE = ClassHelper.make(TypeChecked.TypeCheckingInfo.class);
    /** Cached {@link DefaultGroovyMethods} type. */
    protected static final ClassNode DGM_CLASSNODE = ClassHelper.make(DefaultGroovyMethods.class);
    /** Current encoding protocol for stored type-checking signatures. */
    protected static final int CURRENT_SIGNATURE_PROTOCOL_VERSION = 1;
    /** Constant expression for the current signature protocol version. */
    protected static final Expression CURRENT_SIGNATURE_PROTOCOL = new ConstantExpression(CURRENT_SIGNATURE_PROTOCOL_VERSION, true);
    /** Metadata key for the types a method returns, recorded while its return type is inferred. */
    private static final Object RETURN_TYPES = new Object();
    /** Metadata key for the return type of a method inferred from the values its body returns. */
    private static final Object BODY_RETURN_TYPE = new Object();
    /** Metadata key marking an untyped closure or lambda parameter declared with the type its functional interface gives it. */
    private static final Object FUNCTIONAL_PARAMETER_TYPE = new Object();
    /** Metadata key for the type a method call's value is assigned or returned to, a witness for its type arguments. */
    private static final Object CALL_TARGET_TYPE = new Object();
    /** Cached {@code Closure#getDelegate()} method. */
    protected static final MethodNode GET_DELEGATE = CLOSURE_TYPE.getGetterMethod("getDelegate");
    /** Cached {@code Closure#getOwner()} method. */
    protected static final MethodNode GET_OWNER = CLOSURE_TYPE.getGetterMethod("getOwner");
    /** Cached {@code Closure#getThisObject()} method. */
    protected static final MethodNode GET_THISOBJECT = CLOSURE_TYPE.getGetterMethod("getThisObject");
    /** Cached {@link DelegatesTo} annotation type. */
    protected static final ClassNode DELEGATES_TO = ClassHelper.make(DelegatesTo.class);
    /** Cached {@link DelegatesTo.Target} annotation type. */
    protected static final ClassNode DELEGATES_TO_TARGET = ClassHelper.make(DelegatesTo.Target.class);
    /** Cached {@link ClosureParams} annotation type. */
    protected static final ClassNode CLOSUREPARAMS_CLASSNODE = ClassHelper.make(ClosureParams.class);
    /** Cached {@link NamedParams} annotation type. */
    protected static final ClassNode NAMED_PARAMS_CLASSNODE = ClassHelper.make(NamedParams.class);
    /** Cached {@link NamedParam} annotation type. */
    protected static final ClassNode NAMED_PARAM_CLASSNODE = ClassHelper.make(NamedParam.class);
    /** Deprecated alias for {@link StaticTypeCheckingSupport#LinkedHashMap_TYPE}. */
    @Deprecated(forRemoval = true, since = "4.0.0")
    protected static final ClassNode LINKEDHASHMAP_CLASSNODE = LinkedHashMap_TYPE;
    /** Cached {@link Enumeration} type. */
    protected static final ClassNode ENUMERATION_TYPE = ClassHelper.make(Enumeration.class);

    // interface targets of a list or map literal and the default implementation the runtime cast
    // creates for each; keep in step with DefaultTypeTransformation's table
    private static final Map<String, ClassNode> LIST_LITERAL_DEFAULTS = Map.of(
        SortedSet.class.getName(), ClassHelper.make(TreeSet.class),
        NavigableSet.class.getName(), ClassHelper.make(TreeSet.class),
        Queue.class.getName(), ClassHelper.make(LinkedList.class),
        Deque.class.getName(), ClassHelper.make(LinkedList.class),
        BlockingQueue.class.getName(), ClassHelper.make(LinkedBlockingQueue.class));
    private static final Map<String, ClassNode> MAP_LITERAL_DEFAULTS = Map.of(
        SortedMap.class.getName(), ClassHelper.make(TreeMap.class),
        NavigableMap.class.getName(), ClassHelper.make(TreeMap.class),
        ConcurrentMap.class.getName(), ClassHelper.make(ConcurrentHashMap.class));

    /**
     * A concrete collection class that a list literal initializes through its copy constructor,
     * or else its no-arg constructor followed by addAll, as the runtime cast does, rather than
     * by passing the elements as constructor arguments.
     */
    private static boolean isCopyableCollectionType(final ClassNode type) {
        if (type.isArray() || type.isInterface() || type.isAbstract()
                || !implementsInterfaceOrIsSubclassOf(type, Collection_TYPE)) {
            return false;
        }
        List<ConstructorNode> constructors = type.getDeclaredConstructors();
        if (constructors.isEmpty()) return true; // default constructor
        for (ConstructorNode constructor : constructors) {
            if (constructor.isPrivate()) continue;
            Parameter[] parameters = constructor.getParameters();
            if (parameters.length == 0 || (parameters.length == 1
                    && implementsInterfaceOrIsSubclassOf(ArrayList_TYPE, parameters[0].getType()))) {
                return true;
            }
        }
        return false;
    }

    private static ClassNode literalDefaultImplementation(final ClassNode target, final Expression literal) {
        if (literal instanceof ListExpression) return LIST_LITERAL_DEFAULTS.get(target.redirect().getName());
        if (literal instanceof MapExpression) return MAP_LITERAL_DEFAULTS.get(target.redirect().getName());
        return null;
    }
    /** Cached {@link CharSequence} type (GROOVY-9848: membership operator dispatch). */
    protected static final ClassNode CHAR_SEQUENCE_TYPE = ClassHelper.make(CharSequence.class);
    /** Cached {@link Map.Entry} type. */
    protected static final ClassNode MAP_ENTRY_TYPE = ClassHelper.make(Map.Entry.class);
    /** Cached {@link Iterable} type. */
    protected static final ClassNode ITERABLE_TYPE = ClassHelper.ITERABLE_TYPE;
    private static final ClassNode ASYNC_SUPPORT_TYPE = ClassHelper.make(AsyncSupport.class);
    private static final ClassNode FLOW_PUBLISHER_TYPE = ClassHelper.make(Flow.Publisher.class);

    /** Closure methods that {@code ClosureMetaClass} looks up on the delegate under {@code DELEGATE_ONLY}. */
    private static final Set<String> CLOSURE_DELEGATE_ONLY_METHODS = Set.of("curry", "ncurry", "rcurry", "leftShift", "rightShift");

    private static final List<ClassNode> TUPLE_TYPES = Arrays.stream(ClassHelper.TUPLE_CLASSES).map(ClassHelper::makeWithoutCaching).collect(Collectors.toList());

    /** Cached zero-argument {@code Closure#call()} method. */
    public static final MethodNode CLOSURE_CALL_NO_ARG  = CLOSURE_TYPE.getDeclaredMethod("call", Parameter.EMPTY_ARRAY);
    /** Cached single-argument {@code Closure#call(Object)} method. */
    public static final MethodNode CLOSURE_CALL_ONE_ARG = CLOSURE_TYPE.getDeclaredMethod("call", new Parameter[]{new Parameter(OBJECT_TYPE, "arg")});
    /** Cached varargs {@code Closure#call(Object[])} method. */
    public static final MethodNode CLOSURE_CALL_VARGS   = CLOSURE_TYPE.getDeclaredMethod("call", new Parameter[]{new Parameter(OBJECT_TYPE.makeArray(), "args")});

    /** Empty statement reused for synthetic AST nodes. */
    public static final Statement GENERATED_EMPTY_STATEMENT = EmptyStatement.INSTANCE;

    /**
     * Records each return {@link ReturnAdder} inserts or visits.
     * A return inside a closure is added to that closure's inferred return types.
     * A return in a method is recorded against that method. A return that is in
     * neither throws {@link GroovyBugError}.
     */
    protected final ReturnAdder.ReturnStatementListener returnListener = (returnStatement) -> {
        ClassNode returnType = checkReturnType(returnStatement);
        if (this.typeCheckingContext.getEnclosingClosure() != null) {
            addClosureReturnType(returnType);
        } else if (this.typeCheckingContext.getEnclosingMethod() == null) {
            throw new GroovyBugError("Unexpected return statement at " + returnStatement.getLineNumber() + ":" + returnStatement.getColumnNumber() + " " + returnStatement.getText());
        } else {
            recordMethodReturnType(this.typeCheckingContext.getEnclosingMethod(), returnStatement);
        }
    };

    /** Return adder used to normalize implicit and explicit returns. */
    protected final ReturnAdder returnAdder = new ReturnAdder(returnListener);

    /** Inferred return types read from precompiled methods. */
    private final Map<MethodNode, Optional<ClassNode>> precompiledReturnTypes = new HashMap<>();

    /** Field currently being visited. */
    protected FieldNode currentField;

    /**
     * Type of the value of a final field whose declared type is dynamic, from
     * its initializer and the assignments of the initializer blocks and the
     * constructors. The field keeps its declared type; the flow type refines
     * reads of the field itself within the declaring class. The value
     * {@link #FLOW_TYPE_BLOCKED} marks a field whose value is not one type.
     */
    private static final String FINAL_FIELD_FLOW_TYPE = "stc.finalFieldFlowType";
    private static final Object FLOW_TYPE_BLOCKED = new Object();
    private static final String STATIC_INIT_PULLED = "stc.staticInitPulled";
    private static final String STATIC_INIT_VISITED = "stc.staticInitVisited";
    private static final String OBJECT_INIT_DONE = "stc.objectInitDone";
    /** Property currently being visited. */
    protected PropertyNode currentProperty;
    /** Composite extension chain consulted during type checking. */
    protected DefaultTypeCheckingExtension extension;
    /** Mutable state for the current type-checking run. */
    protected TypeCheckingContext typeCheckingContext;
    /** GEP-19: the record component bindings of the pattern being checked, or {@code null}. */
    private PatternBindingTypes patternBindingTypes;
    /** GEP-19: the subject variable of the pattern arm being checked, whose tests are checked with the arm. */
    private Parameter patternSubject;
    /**
     * The instanceof checks whose outcome guards what is evaluated after them; only these narrow types. Each
     * class and member visit gets its own set, dropped when the visit ends, see {@link #pushInstanceOfGuards()}.
     */
    private Set<Expression> instanceOfGuards = Collections.newSetFromMap(new IdentityHashMap<>());
    /**
     * For the member being checked again, the common type of the types assigned to each closure shared
     * variable that is assigned values of more than one type: a closure or lambda reads the variable as
     * that type, as it may run when the variable holds any of those values, see {@link #checkWithSharedVariableTypes}.
     */
    private Map<Variable, ClassNode> sharedVariableTypes = Collections.emptyMap();
    /**
     * The types assigned to each closure shared variable of the member being checked, after the type
     * of the value a parameter is passed.
     */
    private Map<Variable, List<ClassNode>> sharedVariableAssignments = new IdentityHashMap<>();
    /**
     * The lists of {@code closureSharedVariablesAssignmentTypes} the member being checked added a type to,
     * in order, so that a new check of the member does not add it again.
     */
    private List<List<ClassNode>> sharedVariableTypesAdded = new ArrayList<>();
    /**
     * Closure shared variables read inside a closure or lambda while narrowed by an enclosing
     * {@code instanceof} guard; if reassigned, the guard must be masked even when all assignments have
     * the same static type.
     */
    private Set<Variable> narrowedSharedVariables = Collections.newSetFromMap(new IdentityHashMap<>());
    /**
     * Expressions and variables whose type on the current check came from an unresolved or ambiguous
     * call error, so their fallback {@code Object} type does not spuriously widen shared variables.
     */
    private Set<ASTNode> errorRecoveryNodes = Collections.newSetFromMap(new IdentityHashMap<>());
    /**
     * Closure shared variables that skipped an assignment on the current check because the RHS came from
     * an unresolved or ambiguous call error, so their previous common type is preserved.
     */
    private Set<Variable> errorRecoveryAssignedVariables = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Declared type of the variable whose method {@link #findMethod} is looking up, if any. */
    private ClassNode declaredReceiverType;
    /** Set while {@link #findMethod} looks up a call written on an instance, not on a class, "this" or "super". */
    private boolean instanceReceiver;
    /**
     * Set for a receiver that offers only its static methods, such as the class that
     * a {@code Class} receiver wraps or the class in a static method, and read once
     * by the next {@link #findMethod}.
     */
    private boolean staticOnlyReceiver;

    /**
     * Creates a static type-checking visitor for the supplied source and class.
     */
    public StaticTypeCheckingVisitor(final SourceUnit source, final ClassNode classNode) {
        this.typeCheckingContext = new TypeCheckingContext(this);
        this.typeCheckingContext.pushEnclosingClassNode(classNode);
        this.typeCheckingContext.pushTemporaryTypeInfo();
        this.typeCheckingContext.pushErrorCollector(
                        source.getErrorCollector());
        this.typeCheckingContext.source = source;

        this.extension = new DefaultTypeCheckingExtension(this);
        this.extension.addHandler(new EnumTypeCheckingExtension(this));
        this.extension.addHandler(new TraitTypeCheckingExtension(this));
    }

    /**
     * Associates the visitor with a compilation unit.
     */
    public void setCompilationUnit(final CompilationUnit compilationUnit) {
        typeCheckingContext.setCompilationUnit(compilationUnit);
    }

    /** {@inheritDoc} */
    @Override
    protected SourceUnit getSourceUnit() {
        return typeCheckingContext.getSource();
    }

    /**
     * Initializes the registered type-checking extensions.
     */
    public void initialize() {
        extension.setup();
    }

    /**
     * Returns array of type checking annotations. Subclasses may override this
     * method in order to provide additional types which must be looked up when
     * checking if a method or a class node should be skipped.
     * <p>
     * The default implementation returns {@link TypeChecked}.
     */
    protected ClassNode[] getTypeCheckingAnnotations() {
        return TYPECHECKING_ANNOTATIONS;
    }

    /**
     * Returns the current type checking context. The context is used internally by the type
     * checker during type checking to store various state data.
     *
     * @return the type checking context
     */
    public TypeCheckingContext getTypeCheckingContext() {
        return typeCheckingContext;
    }

    /**
     * Adds a type-checking extension to the active extension chain.
     */
    public void addTypeCheckingExtension(final TypeCheckingExtension extension) {
        this.extension.addHandler(extension);
    }

    private List<TypeCheckingExtension> getTypeCheckingExtensions(final AnnotatedNode classOrMethod) {
        List<Expression> ex = new ArrayList<>();
        for (ClassNode type : getTypeCheckingAnnotations()) {
            for (AnnotationNode anno : classOrMethod.getAnnotations(type)) {
                Expression extensions = anno.getMember("extensions");
                if (extensions instanceof ConstantExpression) {
                    ex.add(extensions);
                } else if (extensions instanceof ListExpression) {
                    ex.addAll(((ListExpression) extensions).getExpressions());
                }
            }
        }
        if (ex.isEmpty()) return Collections.emptyList();
        return ex.stream().filter(e -> e instanceof ConstantExpression).map(pathOrType ->
            new GroovyTypeCheckingExtensionSupport(this, pathOrType.getText(), typeCheckingContext.getCompilationUnit())
        ).collect(Collectors.toList());
    }

    private <Node extends AnnotatedNode> void doWithTypeCheckingExtensions(final Node classOrMethod, final Consumer<Node> visitor) {
        List<TypeCheckingExtension> extensions = getTypeCheckingExtensions(classOrMethod);
        if (extensions.isEmpty()) {
            visitor.accept(classOrMethod);
        } else { // GROOVY-10770: extension composition
            List<TypeCheckingExtension> added = new ArrayList<>();
            for (TypeCheckingExtension ext : extensions) {
                if (extension.addHandler(ext)) {
                    added.add(ext);
                    ext.setup();
                }
            }
            try {
                visitor.accept(classOrMethod);
            } finally {
                for (TypeCheckingExtension ext : added) {
                    extension.removeHandler(ext);
                    ext.finish();
                }
            }
        }
    }

    //--------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    public void visitClass(final ClassNode node) {
        if (shouldSkipClassNode(node)) return;
        if (!extension.beforeVisitClass(node)) {
            Object type = node.getNodeMetaData(INFERRED_TYPE);
            if (type != null) {
                // transformation has already been run on this class node
                // so use a silent collector in order not to duplicate errors
                typeCheckingContext.pushErrorCollector();
            }
            typeCheckingContext.pushEnclosingClassNode(node);
            Set<MethodNode> oldSet = typeCheckingContext.alreadyVisitedMethods;
            typeCheckingContext.alreadyVisitedMethods = new LinkedHashSet<>();
            Set<Expression> oldGuards = pushInstanceOfGuards();
            boolean oldStatic = typeCheckingContext.isInStaticContext;
            if (node instanceof InnerClassNode && ((InnerClassNode) node).isAnonymous()) {
                typeCheckingContext.isInStaticContext = false; // AIC body is an instance context
            }
            try {
                doWithTypeCheckingExtensions(node, classNode -> {
                    SharedVariableExpressionRewriter.rewriteInitializers(classNode);
                    super.visitClass(classNode);
                });
                node.getInnerClasses().forEachRemaining(this::visitClass);
            } finally {
                typeCheckingContext.isInStaticContext = oldStatic;
                typeCheckingContext.alreadyVisitedMethods = oldSet;
                instanceOfGuards = oldGuards;
                typeCheckingContext.popEnclosingClassNode();
                if (type != null) {
                    typeCheckingContext.popErrorCollector();
                }
            }

            node.putNodeMetaData(INFERRED_TYPE, node);
            node.putNodeMetaData(StaticTypeCheckingVisitor.class, Boolean.TRUE);
            // mark all methods as visited. We can't do this in visitMethod because the type checker
            // works in a two pass sequence and we don't want to skip the second pass
            node.getMethods().forEach(n -> n.putNodeMetaData(StaticTypeCheckingVisitor.class, Boolean.TRUE));
            node.getDeclaredConstructors().forEach(n -> n.putNodeMetaData(StaticTypeCheckingVisitor.class, Boolean.TRUE));
        }
        extension.afterVisitClass(node);
    }

    /**
     * Indicates whether the class should be skipped by this visitor.
     */
    protected boolean shouldSkipClassNode(final ClassNode node) {
        return Boolean.TRUE.equals(node.getNodeMetaData(StaticTypeCheckingVisitor.class)) || isSkipMode(node);
    }

    /**
     * Indicates whether the method should be skipped by this visitor.
     */
    protected boolean shouldSkipMethodNode(final MethodNode node) {
        return Boolean.TRUE.equals(node.getNodeMetaData(StaticTypeCheckingVisitor.class)) || isSkipMode(node);
    }

    /**
     * Indicates whether the annotated node is configured for {@link TypeCheckingMode#SKIP}.
     * <p>
     * The most specific annotation wins: a node whose own type-checking annotation has a
     * non-SKIP mode is never skipped, whatever an enclosing class or method declares.
     * Without an annotation of its own, a node inherits skip mode from its enclosing scope.
     */
    public boolean isSkipMode(final AnnotatedNode node) {
        if (node == null) return false;
        boolean explicitNonSkip = false;
        for (ClassNode tca : getTypeCheckingAnnotations()) {
            List<AnnotationNode> annotations = node.getAnnotations(tca);
            if (annotations != null) {
                for (AnnotationNode annotation : annotations) {
                    Expression value = annotation.getMember("value");
                    if (value != null) {
                        if (value instanceof ConstantExpression ce) {
                            if (TypeCheckingMode.SKIP.toString().equals(ce.getValue().toString())) return true;
                        } else if (value instanceof PropertyExpression pe) {
                            if (TypeCheckingMode.SKIP.toString().equals(pe.getPropertyAsString())) return true;
                        }
                    }
                    explicitNonSkip = true;
                }
            }
        }
        if (explicitNonSkip) return false; // GROOVY-12292
        if (node instanceof MethodNode) {
            return isSkipMode(node.getDeclaringClass());
        }
        return isSkippedInnerClass(node);
    }

    /**
     * Tests if a node is an inner class node, and if it is, then checks if the enclosing method is skipped.
     *
     * @return true if the inner class node should be skipped
     */
    protected boolean isSkippedInnerClass(final AnnotatedNode node) {
        if (node instanceof ClassNode type) {
            if (type.getOuterClass() != null) {
                MethodNode enclosingMethod = type.getEnclosingMethod();
                if (enclosingMethod != null && isSkipMode(enclosingMethod)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** {@inheritDoc} */
    @Override
    public void visitClassExpression(final ClassExpression expression) {
        super.visitClassExpression(expression);
        ClassNode cn = expression.getNodeMetaData(INFERRED_TYPE);
        if (cn == null) {
            storeType(expression, getType(expression));
        }
    }

    /**
     * Determines if the two classes belong to the same nest, so a private-access
     * bridge can be generated between them. Identity comparison is deliberate:
     * nest-mates only arise within a single source unit, where the outer-class
     * chain shares {@code ClassNode} instances; name-based {@code equals} could
     * conflate same-named classes from different origins. Accessibility decisions
     * ({@link #isFieldAccessible}) must use the same predicate as bridge marking
     * ({@code checkOrMarkPrivateAccess}), or an access could be admitted for
     * which no bridge is generated.
     */
    private static boolean inSameNest(final ClassNode a, final ClassNode b) {
        return getNestHost(a) == getNestHost(b);
    }

    /**
     * Checks for private field access from closure or nestmate.
     */
    private void checkOrMarkPrivateAccess(final Expression source, final FieldNode fn, final boolean lhsOfAssignment) {
        if (fn != null && fn.isPrivate() && !fn.isSynthetic()) {
            ClassNode declaringClass = fn.getDeclaringClass();
            ClassNode enclosingClass = typeCheckingContext.getEnclosingClassNode();
            if (declaringClass == enclosingClass ? typeCheckingContext.getEnclosingClosure() != null : inSameNest(declaringClass, enclosingClass)) {
                source.putNodeMetaData(lhsOfAssignment ? PV_FIELDS_MUTATION : PV_FIELDS_ACCESS, fn);
            }
        }
    }

    /**
     * Checks for private or protected method access from closure or nestmate.
     */
    private void checkOrMarkPrivateAccess(final Expression source, final MethodNode mn) {
        ClassNode declaringClass = mn.getDeclaringClass();
        ClassNode enclosingClass = typeCheckingContext.getEnclosingClassNode();
        if (declaringClass != enclosingClass || typeCheckingContext.getEnclosingClosure() != null) {
            if (mn.isPrivate() && inSameNest(declaringClass, enclosingClass)) {
                if (source instanceof MethodReferenceExpression // GROOVY-11301: access bridge for lambda
                        && Float.parseFloat(getSourceUnit().getConfiguration().getTargetBytecode()) < 15)
                    declaringClass.getNodeMetaData(PV_METHODS_ACCESS, k -> new LinkedHashSet<MethodNode>()).add(mn);
                source.putNodeMetaData(PV_METHODS_ACCESS, mn);
            } else if (mn.isProtected() && !inSamePackage(enclosingClass, declaringClass)
                    && (!implementsInterfaceOrIsSubclassOf(enclosingClass, declaringClass)
                                    || typeCheckingContext.getEnclosingClosure() != null)) {
                ClassNode cn = enclosingClass;
                do {
                    if (implementsInterfaceOrIsSubclassOf(cn, declaringClass)) {
                        cn.getNodeMetaData(PV_METHODS_ACCESS, k -> new LinkedHashSet<MethodNode>()).add(mn);
                        source.putNodeMetaData(PV_METHODS_ACCESS, mn);
                        break;
                    }
                } while ((cn = cn.getOuterClass()) != null);
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitVariableExpression(final VariableExpression vexp) {
        super.visitVariableExpression(vexp);
        if (storeTypeForSuper(vexp)) return;
        if (storeTypeForThis(vexp)) return;

        final String name = vexp.getName();
        final Variable accessedVariable = vexp.getAccessedVariable();
        final TypeCheckingContext.EnclosingClosure enclosingClosure = typeCheckingContext.getEnclosingClosure();

        if (accessedVariable instanceof DynamicVariable) {
            // a dynamic variable is either a closure property, a class member referenced from a closure, or an undeclared variable

            if (enclosingClosure != null) {
                switch (name) {
                  case "delegate":
                    var dm = getDelegationMetadata(enclosingClosure.getClosureExpression());
                    if (dm != null) {
                        vexp.putNodeMetaData(INFERRED_TYPE, dm.getType());
                        return;
                    }
                    // falls through
                  case "owner":
                    if (hasClosureOwner()) {
                        vexp.putNodeMetaData(INFERRED_TYPE, CLOSURE_TYPE.getPlainNodeReference());
                        return;
                    }
                    // falls through
                  case "thisObject":
                    vexp.putNodeMetaData(INFERRED_TYPE, makeThisObject());
                    return;
                  case "parameterTypes":
                    vexp.putNodeMetaData(INFERRED_TYPE, CLASS_Type.getPlainNodeReference().makeArray());
                    return;
                  case "maximumNumberOfParameters":
                  case "resolveStrategy":
                  case "directive":
                    vexp.putNodeMetaData(INFERRED_TYPE, int_TYPE);
                    return;
                  case "metaClass": // GROOVY-11386
                    vexp.putNodeMetaData(INFERRED_TYPE, METACLASS_TYPE);
                    return;
                }
            }

            if (resolveCopyWithBlockVariable(vexp, name)) return; // GROOVY-12713

            if (tryVariableExpressionAsProperty(vexp, name)) return;

            if (!extension.handleUnresolvedVariableExpression(vexp)) {
                addStaticTypeError("The variable [" + name + "] is undeclared.", vexp);
            }
        } else if (accessedVariable instanceof FieldNode) {
            if (resolveCopyWithBlockVariable(vexp, name)) return; // GROOVY-12713

            if (tryVariableExpressionAsProperty(vexp, name)) {
                ClassNode temporaryType = getInferredTypeFromTempInfo(vexp, null); // GROOVY-9454
                if (temporaryType != null && !isObjectType(temporaryType)) {
                    vexp.putNodeMetaData(INFERRED_TYPE, temporaryType);
                }
                if (vexp.getAccessedVariable() != accessedVariable) { // GROOVY-11360: field hidden by dynamic property
                    if (vexp.getLineNumber() > 0 && !typeCheckingContext.reportedErrors.contains((((long) vexp.getLineNumber()) << 32) + vexp.getColumnNumber())) {
                        String text = "The field: " + accessedVariable.getName() + " of class: " + prettyPrintTypeName(((FieldNode) accessedVariable).getDeclaringClass()) +
                                                " is hidden by a dynamic property. A qualifier is required to reference it.";
                        Token token = new Token(0, name, vexp.getLineNumber(), vexp.getColumnNumber()); // ASTNode to CSTNode
                        typeCheckingContext.getErrorCollector().addWarning(new WarningMessage(WarningMessage.POSSIBLE_ERRORS, text, token, getSourceUnit()));
                    }
                }
            } else if (!extension.handleUnresolvedVariableExpression(vexp)) { // GROOVY-11356
                addStaticTypeError("No such property: " + name + " for class: " + prettyPrintTypeName(typeCheckingContext.getEnclosingClassNode()), vexp);
            }
        } else if (accessedVariable instanceof PropertyNode) {
            if (resolveCopyWithBlockVariable(vexp, name)) return; // GROOVY-12713

            // we must be careful -- the property node may be of a wrong type:
            // if a class contains a getter and a setter of different types or
            // overloaded setters, the type of the property node is arbitrary!
            if (tryVariableExpressionAsProperty(vexp, name)) {
                BinaryExpression enclosingBinaryExpression = typeCheckingContext.getEnclosingBinaryExpression();
                if (enclosingBinaryExpression != null) {
                    Expression leftExpression = enclosingBinaryExpression.getLeftExpression();
                    SetterInfo setterInfo = removeSetterInfo(leftExpression);
                    if (setterInfo != null) {
                        Expression rightExpression = enclosingBinaryExpression.getRightExpression();
                        ensureValidSetter(vexp, leftExpression, rightExpression, setterInfo);
                    }
                }
            } else if (!extension.handleUnresolvedVariableExpression(vexp)) { // GROOVY-11356
                addStaticTypeError("No such property: " + name + " for class: " + prettyPrintTypeName(typeCheckingContext.getEnclosingClassNode()), vexp);
            }
        } else if (accessedVariable != null) {
            VariableExpression localVariable;
            if (accessedVariable instanceof Parameter prm) {
                localVariable = new ParameterVariableExpression(prm);
            } else {
                localVariable = (VariableExpression) accessedVariable;
            }

            ClassNode inferredType = getInferredTypeFromTempInfo(localVariable, localVariable.getNodeMetaData(INFERRED_TYPE));
            if (inferredType != null && !isObjectType(inferredType) && !inferredType.equals(isTraitSelf(vexp))) {
                vexp.putNodeMetaData(INFERRED_TYPE, inferredType);
            } else if (vexp != localVariable) {
                // a reference node may be shared (e.g. by a transform) across branches; drop any type narrowed elsewhere
                vexp.removeNodeMetaData(INFERRED_TYPE);
            }
        }
    }

    private boolean storeTypeForSuper(final VariableExpression vexp) {
        // The shared sentinel cannot record a per-use type. Rewriting replaces it
        // with a fresh node before this visitor runs; this guard is the backstop.
        if (vexp == VariableExpression.SUPER_EXPRESSION) return true;
        if (!vexp.isSuperExpression()) return false;
        storeType(vexp, makeSuper());
        return true;
    }

    private boolean storeTypeForThis(final VariableExpression vexp) {
        // See storeTypeForSuper: a fresh node is required before a type is stored.
        if (vexp == VariableExpression.THIS_EXPRESSION) return true;
        if (!vexp.isThisExpression()) return false;
        // GROOVY-6904, GROOVY-9422: non-static inner class constructor call sets type
        storeType(vexp, !isObjectType(vexp.getType()) ? vexp.getType() : makeThis());
        return true;
    }

    private boolean tryVariableExpressionAsProperty(final VariableExpression vexp, final String dynName) {
        PropertyExpression pexp = thisPropX(true, dynName);
        if (existsProperty(pexp, !typeCheckingContext.isTargetOfEnclosingAssignment(vexp))) {
            vexp.copyNodeMetaData(pexp.getObjectExpression());
            for (Object key : new Object[]{DIRECT_METHOD_CALL_TARGET, DYNAMIC_RESOLUTION, IMPLICIT_RECEIVER, PV_FIELDS_ACCESS, PV_FIELDS_MUTATION, READONLY_PROPERTY, WILDCARD_WRITE_TARGET, WILDCARD_WRITE_KEY}) {
                vexp.putNodeMetaData(key, pexp.getNodeMetaData(key));
            }
            ClassNode type = pexp.getNodeMetaData(INFERRED_TYPE);
            if (vexp.isClosureSharedVariable()) {
                type = wrapTypeIfNecessary(type);
            }
            if (type == null) type = OBJECT_TYPE;
            vexp.putNodeMetaData(INFERRED_TYPE, type); // GROOVY-11007
            String receiver = pexp.getNodeMetaData(IMPLICIT_RECEIVER);
            Boolean dynamic = pexp.getNodeMetaData(DYNAMIC_RESOLUTION);
            // GROOVY-7701, GROOVY-7996: correct false assumption made by VariableScopeVisitor
            if (((receiver != null && !receiver.endsWith("owner")) || Boolean.TRUE.equals(dynamic))
                    && !(vexp.getAccessedVariable() instanceof DynamicVariable)) {
                vexp.setAccessedVariable(new DynamicVariable(dynName, false));
            }
            return true;
        }
        return false;
    }

    /** {@inheritDoc} */
    @Override
    public void visitPropertyExpression(final PropertyExpression expression) {
        boolean readOnly = !typeCheckingContext.isTargetOfEnclosingAssignment(expression);
        if (resolveCopyWithBlockPath(expression)) return; // GROOVY-12713
        if (existsProperty(expression, readOnly)
                || extension.handleUnresolvedProperty(expression)) {
            if (readOnly) { // GROOVY-12305: record narrowed type of instanceof-guarded receiver for later use
                ClassNode temporaryType = getInferredTypeFromTempInfo(expression, expression.getNodeMetaData(INFERRED_TYPE));
                if (temporaryType != null && !isObjectType(temporaryType)) {
                    expression.putNodeMetaData(INFERRED_TYPE, temporaryType);
                }
            }
            return; // resolved or excused
        }
        recordMissingProperty(expression);
    }

    /** {@inheritDoc} */
    @Override
    public void visitAttributeExpression(final AttributeExpression expression) {
        boolean readOnly = true;
        if (existsProperty(expression, readOnly)
                || extension.handleUnresolvedAttribute(expression)) {
            return; // resolved or excused
        }
        recordMissingProperty(expression);
    }

    private void recordMissingProperty(final PropertyExpression expression) {
        FieldNode inaccessibleField = expression.getNodeMetaData("inaccessible field");
        if (inaccessibleField != null) { // GROOVY-12314: the property exists but Java access rules reject it
            addStaticTypeError("Cannot access field: " + inaccessibleField.getName() + " of class: " + prettyPrintTypeName(inaccessibleField.getDeclaringClass())
                    + " from class: " + prettyPrintTypeName(typeCheckingContext.getEnclosingClassNode()), expression.getLineNumber() > 0 ? expression : expression.getProperty());
            return;
        }
        if (expression.getPropertyAsString() == null) {
            addStaticTypeError(expression instanceof AttributeExpression
                    ? "Cannot resolve dynamic attribute name at compile time"
                    : "Cannot resolve dynamic property name at compile time; consider using subscript notation, e.g. receiver[name], instead", expression.getProperty());
            return;
        }

        if (addSharedVariableError(expression, "the " + (expression instanceof AttributeExpression ? "attribute " : "property ") + expression.getPropertyAsString(), false, false)) return;
        var objectExpression = expression.getObjectExpression();
        var objectExpressionType = findCurrentInstanceOfClass(objectExpression, getType(objectExpression));

        String pattern;
        if (!isClassClassNodeWrappingConcreteType(objectExpressionType)) {
            pattern = "No such {0,choice,1#attribute|2#property}: {1} for class: {2}";
        } else {
            objectExpressionType = objectExpressionType.getGenericsTypes()[0].getType();
            pattern = "No such {0,choice,1#attribute|2#property}: {1} for Class or static {0,choice,1#field|2#property} for class: {2}";
        }

        String error = MessageFormat.format(pattern, expression instanceof AttributeExpression ? 1 : 2, expression.getPropertyAsString(), prettyPrintTypeName(wrapTypeIfNecessary(objectExpressionType)));
        ASTNode node = expression.getLineNumber() > 0 ? expression : expression.getProperty(); // GROOVY-11663
        addStaticTypeError(error, node);
    }

    /** {@inheritDoc} */
    @Override
    public void visitRangeExpression(final RangeExpression expression) {
        super.visitRangeExpression(expression);
        ClassNode fromType = getWrapper(getType(expression.getFrom()));
        ClassNode toType = getWrapper(getType(expression.getTo()));
        if (isWrapperInteger(fromType) && isWrapperInteger(toType)) {
            storeType(expression, ClassHelper.make(IntRange.class));
        } else {
            ClassNode rangeType = RANGE_TYPE.getPlainNodeReference();
            rangeType.setGenericsTypes(new GenericsType[]{new GenericsType(lowestUpperBound(fromType, toType))});
            storeType(expression, rangeType);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitBooleanExpression(final BooleanExpression expression) {
        addInstanceOfGuards(expression.getExpression()); // the condition of an if, while, assert or conditional expression
        super.visitBooleanExpression(expression);
    }

    /**
     * Records the instanceof checks of a condition or logical expression that guard what is evaluated after
     * them: those reached through logical operators, {@code &}, {@code |} and {@code !}, a comparison with a
     * boolean literal, a cast to {@code boolean}, the value of an assignment and an instanceof pattern only,
     * which checks its value as {@code instanceof} does. A check that is an operand of any
     * other operator, an argument or an element, such as {@code x instanceof T} in {@code foo(x instanceof T, x)},
     * does not tell anything about the expressions evaluated after it.
     */
    private void addInstanceOfGuards(final Expression expression) {
        Expression expr = stripParentheses(expression);
        if (expr instanceof BooleanExpression be) { // includes NotExpression
            addInstanceOfGuards(be.getExpression());
        } else if (isBinaryOperation(expr, LOGICAL_AND, LOGICAL_OR, BITWISE_AND, BITWISE_OR)) {
            addInstanceOfGuards(((BinaryExpression) expr).getLeftExpression());
            addInstanceOfGuards(((BinaryExpression) expr).getRightExpression());
        } else if (isBinaryOperation(expr, KEYWORD_INSTANCEOF, COMPARE_NOT_INSTANCEOF)) {
            instanceOfGuards.add(expr);
        } else if (expr instanceof BinaryExpression be && getBooleanLiteralComparand(be) != null) {
            instanceOfGuards.add(be); // "c == true" narrows like "c", "c == false" like "!c"
            addInstanceOfGuards(getBooleanLiteralComparand(be));
        } else if (isBinaryOperation(expr, ASSIGN)) { // "b = c" has the value of "c"
            addInstanceOfGuards(((BinaryExpression) expr).getRightExpression());
        } else if (expr instanceof CastExpression ce && (isPrimitiveBoolean(ce.getType()) || isWrapperBoolean(ce.getType()))) {
            addInstanceOfGuards(ce.getExpression());
        } else if (expr instanceof PatternExpression pe && pe.isInstanceOf() && pe.getLowered() != null) {
            addInstanceOfGuards(pe.getLowered()); // "x instanceof T t" is checked as "x instanceof T"
        }
    }

    /**
     * Starts a new set of instanceof guards for a class or member and returns the enclosing set, to restore once
     * it is visited. A guard is recorded and used during the visit of the condition that holds it, so the set of
     * a member is not needed after the member, and a member visited from within an expression of another one,
     * such as a method whose return type is inferred on demand, leaves the guards of that expression alone.
     */
    private Set<Expression> pushInstanceOfGuards() {
        Set<Expression> enclosing = instanceOfGuards;
        instanceOfGuards = Collections.newSetFromMap(new IdentityHashMap<>());
        return enclosing;
    }

    /**
     * Returns the operand that the expression compares with a boolean literal using {@code ==}, {@code !=},
     * {@code ===} or {@code !==}, the literal on either side, or {@code null} for any other expression.
     */
    private static Expression getBooleanLiteralComparand(final BinaryExpression expression) {
        if (isBinaryOperation(expression, COMPARE_EQUAL, COMPARE_NOT_EQUAL, COMPARE_IDENTICAL, COMPARE_NOT_IDENTICAL)) {
            if (isBooleanLiteral(expression.getRightExpression())) return expression.getLeftExpression();
            if (isBooleanLiteral(expression.getLeftExpression())) return expression.getRightExpression();
        }
        return null;
    }

    /**
     * Tells if the expression compares an operand with a boolean literal so that it is true exactly when the
     * operand is false: {@code c == false}, {@code c != true}, {@code false == c} and so on.
     */
    private static boolean isNegatingComparison(final BinaryExpression expression) {
        if (getBooleanLiteralComparand(expression) == null) return false;
        Expression literal = isBooleanLiteral(expression.getRightExpression()) ? expression.getRightExpression() : expression.getLeftExpression();
        boolean equality = isBinaryOperation(expression, COMPARE_EQUAL, COMPARE_IDENTICAL);
        return equality != (Boolean) ((ConstantExpression) literal).getValue();
    }

    private static boolean isBooleanLiteral(final Expression expression) {
        return expression instanceof ConstantExpression constant && constant.getValue() instanceof Boolean;
    }

    /** Strips parentheses and comparisons that do not negate their operand: {@code c == true} is {@code c}. */
    private static Expression stripTrueComparisons(final Expression expression) {
        Expression expr = stripParentheses(expression);
        while (expr instanceof BinaryExpression be && getBooleanLiteralComparand(be) != null && !isNegatingComparison(be)) {
            expr = stripParentheses(getBooleanLiteralComparand(be));
        }
        return expr;
    }

    /** Returns {@code c} for {@code !c}, {@code c == false} or {@code c != true}, and {@code null} otherwise. */
    private static Expression getNegatedOperand(final Expression expression) {
        if (expression instanceof NotExpression not) return not.getExpression();
        if (expression instanceof BinaryExpression be && isNegatingComparison(be)) return getBooleanLiteralComparand(be);
        return null;
    }

    /** {@inheritDoc} */
    @Override
    public void visitNotExpression(final NotExpression expression) {
        typeCheckingContext.pushTemporaryTypeInfo();
        super.visitNotExpression(expression);
        negateTemporaryTypeInfo(typeCheckingContext.temporaryIfBranchTypeInformation.pop(), expression.getExpression());
    }

    /**
     * Records in the enclosing scope what the negation of the given operand tells, from what the operand told
     * in its own scope.
     */
    private void negateTemporaryTypeInfo(final Map<Object, List<ClassNode>> tti, final Expression expression) {
        // GROOVY-12000: a negative ("!instanceof") entry may only be re-flipped into a positive
        // smart-cast when the operand is itself a single negated check, or an "||" whose operands
        // pin their negatives down; "!(L && R)" only guarantees "!L || !R", so drop them there
        Expression operand = stripTrueComparisons(expression);
        if (getNegatedOperand(operand) == null && !isBinaryOperation(operand, COMPARE_NOT_INSTANCEOF, LOGICAL_OR, BITWISE_OR)) {
            List<ClassNode> types = new ArrayList<>();
            Object key = negatedInstanceOfConjunctionKey(operand, types);
            if (key != null) { // !(x !instanceof A && x !instanceof B) is (x instanceof A || x instanceof B)
                tti.clear();
                typeCheckingContext.peekTemporaryTypeInfo(key).add(newUnionTypeClassNode(types));
            } else {
                tti.keySet().removeIf(k -> k instanceof Object[]);
            }
        }
        // GROOVY-9455: !(x instanceof T) shouldn't propagate T as inferred type
        tti.forEach(this::putNotInstanceOfTypeInfo);
    }

    /** {@inheritDoc} */
    @Override
    public void visitBinaryExpression(final BinaryExpression expression) {
        BinaryExpression enclosingBinaryExpression = typeCheckingContext.getEnclosingBinaryExpression();
        typeCheckingContext.pushEnclosingBinaryExpression(expression);
        try {
            int op = expression.getOperation().getType();
            Expression leftExpression = expression.getLeftExpression();
            Expression rightExpression = expression.getRightExpression();
            if (op == LOGICAL_AND || op == LOGICAL_OR) addInstanceOfGuards(expression);

            if (isAssignment(op) && op != EQUAL) {
                // GEP-15: try a dedicated *Assign method on the LHS type before the legacy desugar.
                // When found, the receiver is mutated in place — no reassignment, setter is skipped.
                String assignName = getAssignOperationName(op);
                if (assignName != null) {
                    // Visit a clone of the LHS so that the property/variable visitor doesn't
                    // treat it as the assignment target (which would steer it to the setter and
                    // leave the type unresolved on the read side).
                    ExpressionTransformer readSideCloner = new ExpressionTransformer() {
                        @Override
                        public Expression transform(final Expression expr) {
                            if (expr instanceof VariableExpression) {
                                return ((VariableExpression) expr).clone();
                            }
                            return expr.transformExpression(this);
                        }
                    };
                    Expression lhsRead = readSideCloner.transform(leftExpression);
                    lhsRead.visit(this);
                    rememberExtensionPropertyGetter(leftExpression, lhsRead);
                    ClassNode lhsType = getType(lhsRead);
                    if (!isPrimitiveType(lhsType)) {
                        rightExpression.visit(this);
                        ClassNode rhsType = isNullConstant(rightExpression)
                                ? UNKNOWN_PARAMETER_TYPE
                                : getInferredTypeFromTempInfo(rightExpression, getType(rightExpression));
                        List<MethodNode> candidates = findMethodThrough(leftExpression, lhsType, assignName, rhsType);
                        // GROOVY-12511: dynamic Groovy uses a *Assign method only if the receiver itself responds to
                        // it, and else the base operator, which may be one of an enclosing instance as for "x + y"
                        if (candidates.size() == 1 && !isMethodOfReceiver(candidates.get(0), lhsRead, lhsType)) {
                            candidates = Collections.emptyList();
                        }
                        if (candidates.size() == 1) {
                            MethodNode target = candidates.get(0);
                            expression.putNodeMetaData(COMPOUND_ASSIGN_TARGET, target);
                            storeType(expression, lhsType);
                            // Visit the actual LHS now (without the cloned read-side context) so its
                            // own metadata is populated for codegen, but skip its setterInfo since
                            // *Assign mutates the receiver in place rather than going through a setter.
                            leftExpression.visit(this);
                            removeSetterInfo(leftExpression);
                            typeCheckMethodsWithGenericsOrFail(lhsType, new ClassNode[]{rhsType}, target, rightExpression);
                            return;
                        }
                    }
                }

                ExpressionTransformer cloneMaker = new ExpressionTransformer() {
                    @Override
                    public Expression transform(final Expression expr) {
                        if (expr instanceof VariableExpression) {
                            return ((VariableExpression) expr).clone();
                        }
                        return expr.transformExpression(this);
                    }
                };
                // GROOVY-10628, GROOVY-11563: for "x op= y", find type as if it was "x = x op y"
                Expression readClone = cloneMaker.transform(leftExpression);
                rightExpression = (op == ELVIS_EQUAL || op == NULL_COALESCE_EQUAL ? new ElvisOperatorExpression(readClone, rightExpression, op == NULL_COALESCE_EQUAL) :
                        binX(readClone, Token.newSymbol(TokenUtil.removeAssignment(op), expression.getOperation().getStartLine(), expression.getOperation().getStartColumn()), rightExpression));
                rightExpression.setSourcePosition(expression);

                // the write of a final field by an operator other than ?= or ??= blocks its flow type
                if (op != ELVIS_EQUAL && op != NULL_COALESCE_EQUAL) blockFinalFieldFlow(leftExpression);
                BinaryExpression assignment = assignX(leftExpression, rightExpression, expression);
                visitBinaryExpression(assignment);
                // GROOVY-12535: a map value converted for the assignment is converted for the compound write too
                if (assignment.getRightExpression() instanceof CastExpression cast && cast.getNodeMetaData(MAP_VALUE_CONVERSION) != null) {
                    convertMapValue(expression, cast.getType());
                }
                // GROOVY-12524: the write of leftExpression records the setter; keep the getter too
                rememberExtensionPropertyGetter(leftExpression, readClone);
                rememberDynamicRead(leftExpression, readClone);
                expression.copyNodeMetaData(rightExpression);
                return;
            }

            // GROOVY-7971, GROOVY-8965, GROOVY-10096, GROOVY-10702, et al.
            boolean negation = instanceOfGuards.contains(expression) && isNegatingComparison(expression);
            if (op == LOGICAL_OR || op == BITWISE_OR || op == BITWISE_AND || negation) typeCheckingContext.pushTemporaryTypeInfo();

            ClassNode lType;
            leftExpression.visit(this);
            var setterInfo = removeSetterInfo(leftExpression);
            if (setterInfo != null) { assert op != LOGICAL_OR && op != BITWISE_OR && op != BITWISE_AND && !negation;
                if (ensureValidSetter(expression, leftExpression, rightExpression, setterInfo)) {
                    return;
                }
                lType = getType(leftExpression); // GROOVY-11870
            } else {
                if (op == EQUAL) {
                    lType = getOriginalDeclarationType(leftExpression);
                    applyTargetType(lType, rightExpression);
                } else {
                    lType = getType(leftExpression);
                }
                if (op == BITWISE_AND) { // the right operand is evaluated whatever the left one is
                    var lhs = typeCheckingContext.temporaryIfBranchTypeInformation.pop();
                    typeCheckingContext.pushTemporaryTypeInfo();
                    rightExpression.visit(this);
                    var rhs = typeCheckingContext.temporaryIfBranchTypeInformation.pop();
                    lhs.forEach((key, types) -> typeCheckingContext.peekTemporaryTypeInfo(key).addAll(types));
                    rhs.forEach((key, types) -> typeCheckingContext.peekTemporaryTypeInfo(key).addAll(types));
                } else if (op != LOGICAL_OR && op != BITWISE_OR) { // "|" narrows like "||", see propagateTemporaryTypeInfo
                    rightExpression.visit(this);
                    if (op == EQUAL) typePatternBinding(expression, leftExpression, rightExpression); // GEP-19
                    if (negation) { // "c == false" tells what "!c" does
                        negateTemporaryTypeInfo(typeCheckingContext.temporaryIfBranchTypeInformation.pop(), getBooleanLiteralComparand(expression));
                    }
                } else {
                    var lhs = typeCheckingContext.temporaryIfBranchTypeInformation.pop();
                    typeCheckingContext.pushTemporaryTypeInfo();
                    rightExpression.visit(this);

                    var rhs = typeCheckingContext.temporaryIfBranchTypeInformation.pop();
                    propagateTemporaryTypeInfo(lhs, rhs, leftExpression, rightExpression); // `instanceof` on either side?
                }
            }

            ClassNode rType = isNullConstant(rightExpression)
                    ? isPrimitiveType(lType) ? OBJECT_TYPE : UNKNOWN_PARAMETER_TYPE
                    : getInferredTypeFromTempInfo(rightExpression, getType(rightExpression));
            ClassNode resultType;

            if (op == KEYWORD_IN || op == COMPARE_NOT_IN) {
                // for the "in" or "!in" operator, the receiver and the arguments are reversed
                BinaryExpression reverseExpression = binX(rightExpression, expression.getOperation(), leftExpression);
                resultType = getResultType(rType, op, lType, reverseExpression);
                if (resultType == null) resultType = boolean_TYPE; // GROOVY-10239
                // GROOVY-9848: Map and CharSequence membership (and unknown/Object receivers, resolved at
                // runtime) route through ScriptBytecodeAdapter.isIn -> containsKey / contains. Every other
                // (concrete) receiver keeps the directly-resolved isCase target, so its membership is
                // unchanged and still benefits from static direct dispatch.
                MethodNode inTarget = reverseExpression.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
                if (inTarget != null && !isObjectType(rType)
                        && !isOrImplements(rType, MAP_TYPE)
                        && !isOrImplements(rType, CHAR_SEQUENCE_TYPE)) {
                    storeTargetMethod(expression, inTarget);
                    expression.putNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER, reverseExpression.getNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER));
                }
            } else {
                resultType = getResultType(lType, op, rType, expression);
            }
            if (resultType == null) {
                resultType = lType;
            }

            if (isArrayOp(op)) {
                if (leftExpression instanceof VariableExpression) {//GROOVY-6782
                    if (leftExpression.getNodeMetaData(INFERRED_TYPE) == null) {
                        leftExpression.removeNodeMetaData(INFERRED_RETURN_TYPE);
                        storeType(leftExpression, lType);
                    }
                }
                if (!lType.isArray()
                        && enclosingBinaryExpression != null
                        && enclosingBinaryExpression.getLeftExpression() == expression
                        && isAssignment(enclosingBinaryExpression.getOperation().getType())) {
                    // left hand side of a subscript assignment: map['key'] = ...
                    Expression enclosingExpressionRHS = enclosingBinaryExpression.getRightExpression();
                    if (!(enclosingExpressionRHS instanceof ClosureExpression)) {
                        enclosingExpressionRHS.visit(this);
                    }
                    ClassNode[] arguments = {rType, isNullConstant(enclosingExpressionRHS) // GROOVY-11621
                                ? UNKNOWN_PARAMETER_TYPE : getType(enclosingExpressionRHS)};
                    List<MethodNode> methods = findMethod(lType, "putAt", arguments);
                    if (methods.isEmpty()) {
                        addNoMatchingMethodError(lType, "putAt", arguments, enclosingBinaryExpression);
                    } else if (methods.size() == 1
                            // GROOVY-12535: the assignment converts a value that only the tagged putAt accepts
                            && mapValueTypeToConvertTo(lType, arguments[0], arguments[1]) == null) {
                        typeCheckMethodsWithGenericsOrFail(lType, arguments, methods.get(0), enclosingExpressionRHS);
                    }
                }
            }

            boolean isEmptyDeclaration = (expression instanceof DeclarationExpression
                    && (rightExpression instanceof EmptyExpression || rType == UNKNOWN_PARAMETER_TYPE));
            if (isEmptyDeclaration) {
                expression.putNodeMetaData(INFERRED_TYPE, lType);
                // GROOVY-11353: "def var = null" cannot be a primitive type
                if (isDynamicTyped(lType) && rType == UNKNOWN_PARAMETER_TYPE)
                    lType.putNodeMetaData("non-primitive type", Boolean.TRUE);
            } else if (isAssignment(op)) {
                if (rightExpression instanceof ConstructorCallExpression)
                    inferDiamondType((ConstructorCallExpression) rightExpression, lType);

                // handle unchecked assignment: List<Type> list = []
                resultType = adjustForTargetType(resultType, lType);

                ClassNode originType = getOriginalDeclarationType(leftExpression);
                typeCheckAssignment(expression, leftExpression, originType, rightExpression, resultType);
                // a generic call or spread expression typed by its target gives the variable that type
                ClassNode targetTyped = rightExpression.getNodeMetaData(TARGET_TYPED);
                if (targetTyped != null) resultType = targetTyped;
                // a variable declared with def keeps its initializer for the hint of a failed call
                if (expression instanceof DeclarationExpression && leftExpression instanceof VariableExpression variable
                        && variable.isDynamicTyped() && (rightExpression instanceof MethodCall || rightExpression instanceof PropertyExpression)) {
                    variable.putNodeMetaData(DEF_INITIALIZER, rightExpression);
                }
                // GROOVY-12535: a property or subscript write to a map stores the value as is, through
                // Map.put(Object, Object). A value accepted for the map's value type but not of that type,
                // such as a GString for String, is converted to it, as putAt(Map, Object, Object, Class) does.
                ClassNode mapValueType = mapValueTypeToConvertTo(leftExpression, rType);
                if (mapValueType != null && changesKindForAnInferredValueType(leftExpression, rType, mapValueType)) {
                    // GROOVY-12837: the map's value type is only inferred, as from a map literal, and the value
                    // would become something else to fit it, as false becomes "false"; reads of the entry have
                    // the inferred type, so the value cannot be stored as it is either
                    addStaticTypeError("Cannot assign value of type " + prettyPrintType(rType) + " to a map entry of type "
                            + prettyPrintType(mapValueType) + ", the value type inferred for the map;"
                            + " declare the map's value type to store other values, as in Map<String, Object>", rightExpression);
                } else if (mapValueType != null) {
                    convertMapValue(expression, mapValueType);
                    resultType = mapValueType;
                }
                // check for implicit conversion like "String a = 123", "int[] b = [1,2,3]", "List c = [].stream()", etc.
                if (!implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(resultType), wrapTypeIfNecessary(originType))) {
                    resultType = originType;
                } else {
                    // GROOVY-7549: RHS type may not be accessible to enclosing class
                    int modifiers = resultType.getModifiers();
                    ClassNode enclosingType = typeCheckingContext.getEnclosingClassNode();
                    if (!Modifier.isPublic(modifiers) && !enclosingType.equals(resultType)
                            && !getNestHost(enclosingType).equals(getNestHost(resultType))
                            && (Modifier.isPrivate(modifiers) || !inSamePackage(enclosingType, resultType))) {
                        resultType = originType; // TODO: Find accessible type in hierarchy of resultType?
                    } else if (GenericsUtils.hasUnresolvedGenerics(resultType)) { // GROOVY-9033, GROOVY-10089, et al.
                        Map<GenericsTypeName, GenericsType> enclosing = extractGenericsParameterMapOfThis(typeCheckingContext);
                        resultType = fullyResolveType(resultType, enclosing != null ? enclosing : Collections.emptyMap());
                    }
                }

                // track conditional assignment
                if (leftExpression instanceof VariableExpression
                        && typeCheckingContext.ifElseForWhileAssignmentTracker != null) {
                    var targetVariable = ((VariableExpression) leftExpression).getAccessedVariable();
                    if (targetVariable instanceof Parameter) {
                        targetVariable = new ParameterVariableExpression((Parameter) targetVariable);
                    }
                    if (targetVariable instanceof VariableExpression) {
                        recordAssignment((VariableExpression) targetVariable, resultType);
                    }
                }

                if (isErrorRecoveryExpression(rightExpression)) {
                    if (leftExpression instanceof VariableExpression vexp) {
                        Variable accessed = findTargetVariable(vexp);
                        if (accessed instanceof ASTNode node) errorRecoveryNodes.add(node);
                        if (vexp.isClosureSharedVariable() && accessed != null) errorRecoveryAssignedVariables.add(accessed);
                    }
                } else {
                    if (leftExpression instanceof VariableExpression vexp) {
                        Variable accessed = findTargetVariable(vexp);
                        if (accessed instanceof ASTNode node) errorRecoveryNodes.remove(node);
                    }
                    recordSharedVariableAssignment(leftExpression, resultType);
                }
                storeType(leftExpression, resultType);
                recordFinalFieldAssignment(leftExpression, resultType);

                // propagate closure parameter information
                if (leftExpression instanceof VariableExpression
                        // GROOVY-11400: save to declared variable; skip field, property, parameter or dynamic variable
                        && ((VariableExpression) leftExpression).getAccessedVariable() instanceof VariableExpression targetVariable) {
                    if (rightExpression instanceof ClosureExpression closure) {
                        if (!hasImplicitParameter(closure)) // GROOVY-11394: arrow means zero parameters
                            targetVariable.putNodeMetaData(CLOSURE_ARGUMENTS, getParametersSafe(closure));
                    } else if (rightExpression instanceof VariableExpression
                            && ((VariableExpression) rightExpression).getAccessedVariable() instanceof VariableExpression sourceVariable) {
                        targetVariable.putNodeMetaData(CLOSURE_ARGUMENTS, sourceVariable.getNodeMetaData(CLOSURE_ARGUMENTS));
                    }
                }
            } else if (op == KEYWORD_INSTANCEOF) {
                rType = rightExpression.getType();
                if (lType instanceof WideningCategories.LowestUpperBoundClassNode) lType = lType.getUnresolvedSuperClass();
                ClassNode[] catchTypes = getMultiCatchTypes(leftExpression);
                if (catchTypes != null) lType = new UnionTypeClassNode(catchTypes); // GROOVY-12906
                if (patternSubject != null && leftExpression instanceof VariableExpression subjectVar
                        && subjectVar.getAccessedVariable() == patternSubject) {
                    // GEP-19: a pattern test against the switch subject is checked by checkPatternSwitchLabels
                } else if (lType instanceof UnionTypeClassNode union) {
                    boolean compatible = rType.isInterface();
                    for (int i = 0; !compatible && i < union.getDelegates().length; i += 1) {
                        ClassNode delegate = union.getDelegates()[i];
                        if (delegate instanceof WideningCategories.LowestUpperBoundClassNode) delegate = delegate.getUnresolvedSuperClass(); // GROOVY-12000
                        compatible = delegate.isInterface() || delegate.isDerivedFrom(rType) || rType.isDerivedFrom(delegate);
                    }
                    if (!compatible) {
                        addError("Incompatible instanceof types: " + prettyPrintTypeName(lType) + " and " + prettyPrintTypeName(rType), expression);
                    }
                } else if (!lType.isInterface() && !rType.isInterface() && !(lType.isDerivedFrom(rType) || rType.isDerivedFrom(lType))) {
                    addError("Incompatible instanceof types: " + prettyPrintTypeName(lType) + " and " + prettyPrintTypeName(rType), expression);
                }
                if (instanceOfGuards.contains(expression)) pushInstanceOfTypeInfo(leftExpression, rightExpression);
            } else if (op == COMPARE_NOT_INSTANCEOF) { // GROOVY-6429, GROOVY-8321, GROOVY-8412, GROOVY-8523, GROOVY-9931
                if (instanceOfGuards.contains(expression)) putNotInstanceOfTypeInfo(extractTemporaryTypeInfoKey(leftExpression), Set.of(rightExpression.getType()));
            }
            if (!isEmptyDeclaration) {
                storeType(expression, resultType);
                validateResourceInARM(expression, resultType);
            }

            // GROOVY-5874: if left expression is a closure shared variable, a second pass should be done
            if (leftExpression instanceof VariableExpression vexp && vexp.isClosureSharedVariable()) {
                typeCheckingContext.secondPassExpressions.add(new SecondPassExpression<>(expression, null, getDeclaredReceiverType(vexp), typeCheckingContext.getEnclosingClassNode()));
            }
        } finally {
            typeCheckingContext.popEnclosingBinaryExpression();
        }
    }

    private void propagateTemporaryTypeInfo(final Map<Object, List<ClassNode>> lhs, final Map<Object, List<ClassNode>> rhs,
                                            final Expression leftExpression, final Expression rightExpression) {
        // GROOVY-12000: (x !instanceof A || x !instanceof B) narrows x to A & B in the else branch; keep the
        // negative entries of each operand whose falsity pins them down, merged per key so that the else-branch
        // sign-flip yields the intersection -- the entries are inert in the then branch (never read positively)
        var negatives = new LinkedHashMap<Object, List<ClassNode>>();
        if (canInvertNarrowingForElseBranch(leftExpression)) collectNegativeTypeInfo(lhs, negatives);
        if (canInvertNarrowingForElseBranch(rightExpression)) collectNegativeTypeInfo(rhs, negatives);
        lhs.keySet().removeIf(k -> k instanceof Object[]);
        rhs.keySet().removeIf(k -> k instanceof Object[]);

        // GROOVY-12393: VOID_TYPE is not an instanceof type; it marks a write to the
        // variable (see storeType) that voids earlier instanceof guards. Carry the
        // marker to the enclosing scope and keep it out of the union types below.
        for (var map : List.of(lhs, rhs)) {
            for (var it = map.entrySet().iterator(); it.hasNext(); ) {
                var entry = it.next();
                if (entry.getValue().removeIf(VOID_TYPE::equals)) {
                    List<ClassNode> enclosing = typeCheckingContext.peekTemporaryTypeInfo(entry.getKey());
                    if (!enclosing.contains(VOID_TYPE)) enclosing.add(VOID_TYPE);
                    if (entry.getValue().isEmpty()) it.remove();
                }
            }
        }

        for (var entry : lhs.entrySet()) {
            if (rhs.containsKey(entry.getKey())) {
                // main case: (x instanceof A || x instanceof B) produces A|B type
                ClassNode t = newUnionTypeClassNode(DefaultGroovyMethods.plus(entry.getValue(), rhs.get(entry.getKey())));
                typeCheckingContext.peekTemporaryTypeInfo(entry.getKey()).add(t);
            } else if (entry.getKey() instanceof Variable v) {
                // edge case: (x instanceof A || ...) produces A|typeof(x) type
                ClassNode t = newUnionTypeClassNode(DefaultGroovyMethods.plus(entry.getValue(), v instanceof ASTNode n ? getType(n) : v.getType()));
                typeCheckingContext.peekTemporaryTypeInfo(v).add(t);
            }
        }

        rhs.keySet().removeAll(lhs.keySet());

        for (var entry : rhs.entrySet()) {
            if (entry.getKey() instanceof Variable v) {
                // edge case: (... || x instanceof B) produces typeof(x)|B type
                var types = new LinkedList<>(entry.getValue());
                types.addFirst(v instanceof ASTNode n ? getType(n) : v.getType());
                typeCheckingContext.peekTemporaryTypeInfo(v).add(newUnionTypeClassNode(types));
            }
        }

        negatives.forEach(this::putNotInstanceOfTypeInfo);
    }

    private static void collectNegativeTypeInfo(final Map<Object, List<ClassNode>> tti, final Map<Object, List<ClassNode>> negatives) {
        for (var entry : tti.entrySet()) {
            if (entry.getKey() instanceof Object[] arr) {
                negatives.computeIfAbsent(arr[1], k -> new ArrayList<>()).addAll(entry.getValue());
            }
        }
    }

    private void validateResourceInARM(final BinaryExpression expression, final ClassNode lType) {
        if (expression instanceof DeclarationExpression
                && TryCatchStatement.isResource(expression)
                && !isOrImplements(lType, AUTOCLOSEABLE_TYPE)) {
            addError("Resource[" + lType.getName() + "] in ARM should be of type AutoCloseable", expression);
        }
    }

    private void applyTargetType(final ClassNode target, final Expression source) {
        if (source instanceof TernaryExpression ternary) { // the target type of a conditional is that of its branches
            applyTargetType(target, ternary.getTrueExpression());
            applyTargetType(target, ternary.getFalseExpression());
            return;
        }
        if (isClosureWithType(target)) {
            if (source instanceof ClosureExpression) {
                GenericsType returnType = target.getGenericsTypes()[0];
                storeInferredReturnType(source, getCombinedBoundType(returnType));
            }
        } else if (isFunctionalInterface(target)) {
            if (source instanceof ClosureExpression) {
                inferParameterAndReturnTypesOfClosureOnRHS(target, (ClosureExpression) source);
            } else if (source instanceof MapExpression) { // GROOVY-7141
                List<MapEntryExpression> spec = ((MapExpression) source).getMapEntryExpressions();
                if (spec.size() == 1 && spec.get(0).getValueExpression() instanceof ClosureExpression
                        && findSAM(target).getName().equals(spec.get(0).getKeyExpression().getText())) {
                    inferParameterAndReturnTypesOfClosureOnRHS(target, (ClosureExpression) spec.get(0).getValueExpression());
                }
            } else if (source instanceof MethodReferenceExpression) {
                LambdaExpression lambda = constructLambdaExpressionForMethodReference(target, (MethodReferenceExpression) source);

                inferParameterAndReturnTypesOfClosureOnRHS(target, lambda);
                source.putNodeMetaData(PARAMETER_TYPE, lambda.getNodeMetaData(PARAMETER_TYPE));
                source.putNodeMetaData(CLOSURE_ARGUMENTS, extractTypesFromParameters(lambda.getParameters()));
            } else if (source instanceof MethodPointerExpression) { // as for a method pointer argument
                source.putNodeMetaData(PARAMETER_TYPE, target);
            }
        }
        if ((source instanceof MethodCallExpression || source instanceof StaticMethodCallExpression)
                && target != null && !isDynamicTyped(target) && !isObjectType(target) && !isPrimitiveVoid(target)) {
            source.putNodeMetaData(CALL_TARGET_TYPE, target); // GROOVY-12727
        }
    }

    private void inferParameterAndReturnTypesOfClosureOnRHS(final ClassNode lhsType, final ClosureExpression rhsExpression) {
        ClassNode[] samParameterTypes;
        {
            Tuple2<ClassNode[], ClassNode> typeInfo = GenericsUtils.parameterizeSAM(lhsType);
            storeInferredReturnType(rhsExpression, typeInfo.getV2());
            samParameterTypes = typeInfo.getV1();
        }

        Parameter[] closureParameters = getParametersSafe(rhsExpression);
        if (samParameterTypes.length == 1 && hasImplicitParameter(rhsExpression)) {
            Variable it = rhsExpression.getVariableScope().getDeclaredVariable("it"); // GROOVY-7141
            closureParameters = new Parameter[]{it instanceof Parameter ? (Parameter) it : new Parameter(dynamicType(),"it")};
        }

        int n = closureParameters.length;
        ClassNode[] expectedTypes = samParameterTypes;
out:    if ((samParameterTypes.length == 1 && isOrImplements(samParameterTypes[0], LIST_TYPE)) // GROOVY-11092
                && (n != 1 || !typeCheckMethodArgumentWithGenerics(GenericsUtils.nonGeneric(closureParameters[0].getOriginType()), samParameterTypes[0], false))) {
            int itemCount = TUPLE_TYPES.indexOf(samParameterTypes[0]);
            if (itemCount >= 0) {//Tuple[0-16]
                if (itemCount != n) break out;
                GenericsType[] spec = samParameterTypes[0].getGenericsTypes();
                if (spec != null) { // edge case: raw type or Tuple0 falls through
                    expectedTypes = Arrays.stream(spec).map(GenericsType::getType).toArray(ClassNode[]::new);
                    break out;
                }
            }
            expectedTypes = new ClassNode[n];
            Arrays.fill(expectedTypes, inferLoopElementType(samParameterTypes[0]));
        }

        if (n == expectedTypes.length) {
            for (int i = 0; i < n; i += 1) {
                Parameter parameter = closureParameters[i];
                if (parameter.isDynamicTyped()) {
                    ClassNode type = expectedTypes[i].getPlainNodeReference(false); // GROOVY-11479
                    if (!expectedTypes[i].isGenericsPlaceHolder())
                        type.setGenericsTypes(expectedTypes[i].getGenericsTypes());
                    parameter.setType(type); // GROOVY-11083, GROOVY-11085, et al.
                    if (!hasImplicitParameter(rhsExpression)) { // an implicit "it" is still declared Object
                        parameter.putNodeMetaData(FUNCTIONAL_PARAMETER_TYPE, Boolean.TRUE);
                    }
                } else {
                    checkParamType(parameter, expectedTypes[i], i == n-1, rhsExpression instanceof LambdaExpression);
                }
            }
            rhsExpression.putNodeMetaData(CLOSURE_ARGUMENTS, expectedTypes);
        } else {
            addStaticTypeError("Wrong number of parameters for method target: " + toMethodParametersString(findSAM(lhsType).getName(), samParameterTypes), rhsExpression);
        }

        rhsExpression.putNodeMetaData(PARAMETER_TYPE, expectedTypes == samParameterTypes ? lhsType : null);
    }

    private void checkParamType(final Parameter source, final ClassNode target, final boolean isLast, final boolean lambda) {
        if (/*lambda ? !source.getOriginType().isDerivedFrom(target) :*/!typeCheckMethodArgumentWithGenerics(source.getOriginType(), target, isLast))
            addStaticTypeError("Expected type " + prettyPrintType(target) + " for " + (lambda ? "lambda" : "closure") + " parameter: " + source.getName(), source);
    }

    /**
     * Given a binary expression corresponding to an assignment, will check that
     * the type of the RHS matches one of the possible setters and if not, throw
     * a type checking error.
     *
     * @param expression      the assignment expression
     * @param leftExpression  left expression of the assignment
     * @param rightExpression right expression of the assignment
     * @param setterInfo      possible setters
     * @return {@code false} if valid setter found or {@code true} if type checking error created
     */
    private boolean ensureValidSetter(final Expression expression, final Expression leftExpression, final Expression rightExpression, final SetterInfo setterInfo) {
        // for expressions like foo = { ... }
        // we know that the RHS type is a closure
        // but we must check if the binary expression is an assignment
        // because we need to check if a setter uses @DelegatesTo
        // GROOVY-12513: a variable declared with a superclass of the type flow typing narrows it to keeps that superclass
        // as its origin type, so that a private setter of the declared type is found here as by the property lookup
        ClassNode declaredType = leftExpression instanceof PropertyExpression pe ? getDeclaredReceiverType(pe.getObjectExpression()) : null;
        boolean narrowed = declaredType != null && !declaredType.equals(setterInfo.receiverType) && setterInfo.receiverType.isDerivedFrom(declaredType)
                && setterInfo.setters.stream().anyMatch(setter -> setter.isPrivate() && setter.getDeclaringClass().equals(declaredType));
        VariableExpression receiver = varX("%", narrowed ? declaredType : setterInfo.receiverType);
        receiver.setType(setterInfo.receiverType); // same as origin type, unless narrowed
        // the setter is selected for the narrower type, as for a call of it, with the private setter of the declared type
        if (narrowed) receiver.putNodeMetaData(INFERRED_TYPE, setterInfo.receiverType);

        Function<Expression, MethodNode> setterCall = (value) -> {
            typeCheckingContext.pushEnclosingBinaryExpression(null); // GROOVY-10628: LHS re-purposed
            try {
                MethodCallExpression call = callX(receiver, setterInfo.name, value);
                call.setImplicitThis(false);
                visitMethodCallExpression(call);
                return call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
            } finally {
                typeCheckingContext.popEnclosingBinaryExpression();
            }
        };

        Function<MethodNode, ClassNode> setterType = (setter) -> {
            ClassNode type = setter.getParameters()[0].getOriginType();
            if (!setter.isStatic() && !(setter instanceof ExtensionMethodNode) && GenericsUtils.hasUnresolvedGenerics(type)) {
                type = applyGenericsContext(extractPlaceHolders(setterInfo.receiverType, setter.getDeclaringClass()), type);
            }
            return type;
        };

        Expression valueExpression = rightExpression;
        // for "x op= y", find type as if it was "x = x op y"
        if (isCompoundAssignment(expression)) {
            Token op = ((BinaryExpression) expression).getOperation();
            if (op.getType() == ELVIS_EQUAL || op.getType() == NULL_COALESCE_EQUAL) { // GROOVY-10419: "x ?= y" and "x ??= y"
                valueExpression = new ElvisOperatorExpression(leftExpression, rightExpression, op.getType() == NULL_COALESCE_EQUAL);
            } else {
                op = Token.newSymbol(TokenUtil.removeAssignment(op.getType()), op.getStartLine(), op.getStartColumn());
                valueExpression = binX(leftExpression, op, rightExpression);
            }
        }

        MethodNode methodTarget = setterCall.apply(valueExpression);
        if (methodTarget == null && !isCompoundAssignment(expression)) {
            // if no direct match, try implicit conversion
            for (MethodNode setter : setterInfo.setters) {
                ClassNode lType = setterType.apply(setter);
                ClassNode rType = getDeclaredOrInferredType(valueExpression);
                if (lType.isArray() && valueExpression instanceof ListExpression) {
                    rType = inferLoopElementType(rType).makeArray(); // GROOVY-7506
                }
                if (checkCompatibleAssignmentTypes(lType, rType, valueExpression, false)) {
                    methodTarget = setterCall.apply(castX(lType, valueExpression));
                    if (methodTarget != null) {
                        break;
                    }
                }
            }
        }

        if (methodTarget != null) {
            for (MethodNode setter : setterInfo.setters) {
                if (setter == methodTarget) {
                    leftExpression.putNodeMetaData(DIRECT_METHOD_CALL_TARGET, methodTarget);
                    if (!methodTarget.isStatic()) checkSuperCallFromClosure(leftExpression, methodTarget);
                    leftExpression.removeNodeMetaData(INFERRED_TYPE); // clear assumption
                    storeType(leftExpression, setterType.apply(methodTarget));
                    break;
                }
            }
            return false;
        } else {
            List<MethodNode> visibleSetters = filterMethodsByVisibility(setterInfo.setters, typeCheckingContext.getEnclosingClassNode());
            if (visibleSetters.isEmpty()) {
                String message; // GROOVY-11223
                if (setterInfo.setters.size() == 1) {
                    message = String.format("Cannot access method: %2$s of class: %1$s",
                        prettyPrintTypeName(setterInfo.setters.get(0).getDeclaringClass()),
                        toMethodParametersString(setterInfo.name, extractTypesFromParameters(setterInfo.setters.get(0).getParameters())));
                } else {
                    message = "Cannot access methods: " + prettyPrintMethodList(setterInfo.setters);
                }
                addStaticTypeError(message, leftExpression);
            } else {
                List<ClassNode> targetTypes = visibleSetters.stream().map(setterType).toList();
                addAssignmentError(newUnionTypeClassNode(targetTypes), getType(valueExpression), expression);
            }
            return true;
        }
    }

    private static boolean isClosureWithType(final ClassNode type) {
        if (!CLOSURE_TYPE.equals(type)) return false;
        GenericsType[] gts = type.getGenericsTypes();
        return gts != null && gts.length == 1;
    }

    // GROOVY-12524: the write records the setter; keep the extension getter for static compilation
    private static void rememberExtensionPropertyGetter(final Expression target, final Expression read) {
        MethodNode getter = read.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        if (getter instanceof ExtensionMethodNode && getter.getParameters().length == 0) {
            target.putNodeMetaData(StaticCompilationMetadataKeys.EXTENSION_PROPERTY_GETTER, getter);
        }
    }

    // GROOVY-12594: the target of a compound assignment, or the operand of ++ or --, is also its read; if
    // the read was resolved dynamically and no setter was selected for the write, resolve the target dynamically as well
    private static void rememberDynamicRead(final Expression target, final Expression read) {
        Object dynamic = read.getNodeMetaData(DYNAMIC_RESOLUTION);
        if (dynamic != null && target instanceof PropertyExpression
                && target.getNodeMetaData(DYNAMIC_RESOLUTION) == null
                && target.getNodeMetaData(DIRECT_METHOD_CALL_TARGET) == null) {
            target.putNodeMetaData(DYNAMIC_RESOLUTION, dynamic);
        }
    }

    private static boolean isCompoundAssignment(final Expression exp) {
        if (exp instanceof BinaryExpression) {
            Token op = ((BinaryExpression) exp).getOperation();
            return isAssignment(op.getType()) && op.getType() != EQUAL;
        }
        return false;
    }

    /**
     * Returns the declared type of the left-hand side before any flow-based refinement.
     */
    protected ClassNode getOriginalDeclarationType(final Expression lhs) {
        Variable var = null;
        if (lhs instanceof FieldExpression) {
            var = ((FieldExpression) lhs).getField();
        } else if (lhs instanceof VariableExpression) {
            var = findTargetVariable((VariableExpression) lhs);
        }
        if (var instanceof Parameter && ((Parameter) var).getNodeMetaData(FUNCTIONAL_PARAMETER_TYPE) != null) {
            return var.getType(); // GROOVY-12747: the parameter is declared with its inferred type, so a value is cast to it
        }
        return var != null && !(var instanceof DynamicVariable) ? var.getOriginType() : getType(lhs);
    }

    /**
     * Infers generic arguments for constructor calls that use the diamond operator.
     */
    protected void inferDiamondType(final ConstructorCallExpression cce, final ClassNode lType) {
        ClassNode cceType = cce.getType(), inferredType = lType;
        boolean isAIC = cce.isUsingAnonymousInnerClass();
        if (isAIC) {
            ClassNode diamond = GenericsUtils.diamondTargetOfAnonymousClass(cce.getType());
            if (diamond != null) cceType = diamond;
        }
        // check if constructor call expression makes use of the diamond operator
        if (cceType.getGenericsTypes() != null && cceType.getGenericsTypes().length == 0) {
            ArgumentListExpression argumentList = InvocationWriter.makeArgumentList(cce.getArguments());
            ConstructorNode constructor = cce.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
            if (isAIC && constructor != null && constructor.getDeclaringClass() != cceType.redirect()) {
                constructor = matchingConstructor(cceType.redirect(), argumentList.getExpressions().size());
            }
            if (!argumentList.getExpressions().isEmpty() && constructor != null) {
                ClassNode type = GenericsUtils.parameterizeType(cceType, cceType);
                type = inferReturnTypeGenerics(type, constructor, argumentList);
                if (lType.getGenericsTypes() != null // GROOVY-10367: nothing to inspect
                        && (type.toString(false).indexOf('#') > 0 // GROOVY-9983, GROOVY-10291, GROOVY-10368: unresolved generic
                        // GROOVY-6232, GROOVY-9956: if cce not assignment compatible, process target as additional type witness
                        || checkCompatibleAssignmentTypes(lType, type, cce) && !GenericsUtils.buildWildcardType(lType).isCompatibleWith(type))) {
                    // allow covariance of each type parameter, but maintain semantics for nested generics

                    ClassNode pType = GenericsUtils.parameterizeType(lType, type);
                    GenericsType[] lhs = pType.getGenericsTypes(), rhs = type.getGenericsTypes();
                    if (lhs == null || rhs == null || lhs.length != rhs.length) throw new GroovyBugError(
                            "Parameterization failed: " + prettyPrintType(pType) + " ~ " + prettyPrintType(type));

                    if (IntStream.range(0, lhs.length).allMatch(i ->
                            GenericsUtils.buildWildcardType(getCombinedBoundType(lhs[i])).isCompatibleWith(rhs[i].getType()))) {
                        type = pType; // lType proved to be a viable type witness
                    }
                }
                inferredType = type;
            }
            // GROOVY-10344, GROOVY-10847: "T t = new C<>()" where "T" may extend another type parameter
            while (inferredType.isGenericsPlaceHolder() && asBoolean(inferredType.getGenericsTypes())) {
                inferredType = getCombinedBoundType(inferredType.getGenericsTypes()[0]);
            }
            adjustGenerics(inferredType, cceType);
            storeType(cce, isAIC ? cce.getType() : cceType);
        }
    }

    private static ConstructorNode matchingConstructor(final ClassNode type, final int argumentCount) {
        if (type == null || type.isInterface()) return null;
        for (ConstructorNode ctor : type.getDeclaredConstructors()) {
            if (ctor.getParameters().length == argumentCount) return ctor;
        }
        return null;
    }

    private void adjustGenerics(final ClassNode source, final ClassNode target) {
        GenericsType[] genericsTypes = source.getGenericsTypes();
        if (genericsTypes == null) { // Map foo = new HashMap<>()
            genericsTypes = target.redirect().getGenericsTypes().clone();
            for (int i = 0, n = genericsTypes.length; i < n; i += 1) {
                GenericsType gt = genericsTypes[i];
                // GROOVY-10055: handle diamond or raw
                ClassNode cn = gt.getUpperBounds() != null
                        ? gt.getUpperBounds()[0] : gt.getType().redirect();
                genericsTypes[i] = cn.getPlainNodeReference().asGenericsType();
            }
        } else {
            // GROOVY-11192: mapping between source and target type parameter(s)
            if (!source.equals(target)) {
                assert source.isInterface() ? target.implementsInterface(source) : target.isDerivedFrom(source);
                ClassNode mapped = adjustForTargetType(target, source);
                genericsTypes = mapped.getGenericsTypes();
            }
            genericsTypes = genericsTypes.clone();
            for (int i = 0, n = genericsTypes.length; i < n; i += 1) {
                GenericsType gt = genericsTypes[i];
                genericsTypes[i] = new GenericsType(gt.getType(),
                        gt.getUpperBounds(), gt.getLowerBound());
                genericsTypes[i].setWildcard(gt.isWildcard()); // GROOVY-10310
            }
        }
        target.setGenericsTypes(genericsTypes);
    }

    private boolean typeCheckMultipleAssignmentAndContinue(final Expression leftExpression, final Expression rightExpression) {
        // GEP-20 dispatch by LHS shape. Detect rest binders and map-style binders up front;
        // the existing literal-RHS pathway lives inside typeCheckMultipleAssignmentPositional.
        // The rest- and map-style helpers are currently scaffolding that delegates back to the
        // positional path; subsequent slices fill them in (rest-aware size handling, container-
        // type inference, property-typed map-style binders, declared-type RHS support).
        TupleExpression tuple = (TupleExpression) leftExpression;
        boolean hasRest = false, hasMapKey = false;
        for (Expression e : tuple.getExpressions()) {
            if (Boolean.TRUE.equals(e.getNodeMetaData(MultipleAssignmentMetadata.REST_BINDING))) hasRest = true;
            if (e.getNodeMetaData(MultipleAssignmentMetadata.MAP_KEY) != null) hasMapKey = true;
        }
        if (hasMapKey) {
            return typeCheckMultipleAssignmentMapStyle(leftExpression, rightExpression);
        }
        if (hasRest) {
            return typeCheckMultipleAssignmentRest(leftExpression, rightExpression);
        }
        return typeCheckMultipleAssignmentPositional(leftExpression, rightExpression);
    }

    private boolean typeCheckMultipleAssignmentPositional(final Expression leftExpression, Expression rightExpression) {
        if (rightExpression instanceof VariableExpression || rightExpression instanceof PropertyExpression || rightExpression instanceof MethodCall) {
            ClassNode inferredType = inferredOrDeclaredType(rightExpression);
            GenericsType[] genericsTypes = inferredType.getGenericsTypes();
            ListExpression listExpression = new ListExpression();
            listExpression.setSourcePosition(rightExpression);

            // convert Tuple[1-16] bearing expressions to mock list for checking
            for (int n = TUPLE_TYPES.indexOf(inferredType), i = 0; i < n; i += 1) {
                ClassNode type = (genericsTypes != null ? genericsTypes[i].getType() : OBJECT_TYPE);
                listExpression.addExpression(varX("v" + (i + 1), type));
            }
            if (!listExpression.getExpressions().isEmpty()) {
                rightExpression = listExpression;
            } else {
                rightExpression = synthesizeIndexableRhs(leftExpression, rightExpression, inferredType);
            }
        } else if (rightExpression instanceof RangeExpression) {
            ListExpression listExpression = new ListExpression();
            listExpression.setSourcePosition(rightExpression);
            ClassNode type = getType(((RangeExpression) rightExpression).getFrom());
            TupleExpression tuple = (TupleExpression) leftExpression;
            for (int i = 0; i < tuple.getExpressions().size(); i++) {
                Expression expression = indexX(rightExpression, constX(i, true));
                expression.putNodeMetaData(INFERRED_TYPE, type);
                listExpression.addExpression(expression);
            }
            if (!listExpression.getExpressions().isEmpty()) {
                rightExpression = listExpression;
            }
        }

        // Final indexable-RHS fallback: anything still not a ListExpression (e.g. String /
        // GString constants, closure-call results that didn't match Tuple1..16) — try the
        // indexable synthesis based on the RHS's static type.
        if (!(rightExpression instanceof ListExpression)) {
            ClassNode rhsType = inferredOrDeclaredType(rightExpression);
            rightExpression = synthesizeIndexableRhs(leftExpression, rightExpression, rhsType);
        }

        if (!(rightExpression instanceof ListExpression values)) {
            addStaticTypeError("Multiple assignments without list or tuple on the right-hand side are unsupported in static type checking mode", rightExpression);
            return false;
        }

        TupleExpression tuple = (TupleExpression) leftExpression;
        List<Expression> tupleExpressions = tuple.getExpressions();
        List<Expression> valueExpressions = values.getExpressions();

        if (tupleExpressions.size() > valueExpressions.size()) {
            addStaticTypeError("Incorrect number of values. Expected:" + tupleExpressions.size() + " Was:" + valueExpressions.size(), values);
            return false;
        }

        for (int i = 0, n = tupleExpressions.size(); i < n; i += 1) {
            Expression tupleExpression = tupleExpressions.get(i);
            ClassNode valueType = getType(valueExpressions.get(i));
            // GROOVY-12455: assign a property through its setter, not its getter
            Boolean setterError = ensureValidSetterForMultipleAssignmentTarget(tupleExpression, valueType);
            if (setterError != null) {
                if (setterError) return false;
                continue;
            }
            ClassNode originType = getOriginalDeclarationType(tupleExpression);
            ClassNode targetType = tupleExpression instanceof VariableExpression variable && variable.isClosureSharedVariable()
                    ? originType : getType(tupleExpression);
            if (!isAssignableTo(valueType, targetType)) {
                addStaticTypeError("Cannot assign value of type " + prettyPrintType(valueType) + " to variable of type " + prettyPrintType(targetType), rightExpression);
                return false;
            }
            // GROOVY-12228: check for implicit conversion like "String a = 123" or "Long b = 1";
            // as for single assignment, the target then holds its declared type, not the value type
            if (!implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(valueType), wrapTypeIfNecessary(originType))) {
                valueType = originType;
            }
            recordSharedVariableAssignment(tupleExpression, valueType);
            storeType(tupleExpression, valueType);
        }

        return true;
    }

    /**
     * A multiple-assignment target was visited as part of the tuple, so a property reached
     * through its accessors was resolved for reading (it carries the getter). Resolve it
     * again as the target of an assignment of the given value type, as for a single assignment,
     * so that it records the setter.
     *
     * @return {@code null} if the target still needs the usual assignment checks, otherwise whether an error was reported
     */
    private Boolean ensureValidSetterForMultipleAssignmentTarget(final Expression target, final ClassNode valueType) {
        MethodNode getter = target.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        if (!(target instanceof VariableExpression) || getter == null || getter.getParameters().length != 0) {
            return null;
        }
        int errorCount = typeCheckingContext.getErrorCollector().getErrorCount();
        Expression value = varX("%", valueType);
        BinaryExpression assignment = assignX(target, value, target);
        typeCheckingContext.pushEnclosingBinaryExpression(assignment);
        try {
            target.visit(this); // a property node target checks its setter here
        } finally {
            typeCheckingContext.popEnclosingBinaryExpression();
        }
        SetterInfo setterInfo = removeSetterInfo(target);
        if (setterInfo != null) {
            return ensureValidSetter(assignment, target, value, setterInfo);
        }
        if (typeCheckingContext.getErrorCollector().getErrorCount() > errorCount || addedReadOnlyPropertyError(target)) {
            return true;
        }
        MethodNode setter = target.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        if (setter == null || setter.getParameters().length != 1) {
            addStaticTypeError("Cannot set read-only property: " + ((VariableExpression) target).getName(), target);
            return true;
        }
        return null; // the setter of a property node: check the value type as for a field
    }

    /**
     * GEP-20 rest binding under static checking. Handles both list-literal RHS and
     * declared-type RHS (List, array, String, Range, Set, Iterator, Stream — anything with a
     * typed {@code getAt(int)} or {@code iterator()} inferable element type). The rest
     * variable's inferred type tracks the runtime dispatch in
     * {@code MultipleAssignmentSupport.tailRest}: {@code List<T>} for Path B receivers
     * (those that support {@code getAt(IntRange)}); {@code Stream<T>} for {@code Stream}
     * RHS (Path A, tail rest only); {@code Iterator<T>} for any other Path C receiver
     * (tail rest only). Head and middle rest reject Path C and Path A receivers as a
     * static type error.
     */
    private boolean typeCheckMultipleAssignmentRest(final Expression leftExpression, final Expression rightExpression) {
        if (rightExpression instanceof ListExpression values) {
            return typeCheckRestAgainstListLiteral((TupleExpression) leftExpression, values, rightExpression);
        }
        // Any RHS with a statically-resolvable getAt(int) (or known shape via declared type)
        // routes through the declared-type path; this covers variables, properties, method
        // calls, constants (e.g. String literals), closure invocations, etc.
        return typeCheckRestAgainstDeclaredType((TupleExpression) leftExpression, rightExpression);
    }

    private boolean typeCheckRestAgainstListLiteral(final TupleExpression tuple, final ListExpression values, final Expression rightExpression) {
        List<Expression> tupleExpressions = tuple.getExpressions();
        List<Expression> valueExpressions = values.getExpressions();
        int tupleSize = tupleExpressions.size();
        int valueSize = valueExpressions.size();

        int restIndex = restIndexOf(tuple);
        int fixedAfter = tupleSize - restIndex - 1;

        // Per GEP-20: lower sizes are forgiving (getAt(int) returns null for OOB,
        // getAt(IntRange) returns empty for inverted ranges). Skip the strict size check.

        // Fixed slots before the rest binding: pairwise from index 0.
        for (int i = 0; i < restIndex; i++) {
            if (i >= valueSize) break;
            ClassNode valueType = getType(valueExpressions.get(i));
            ClassNode targetType = getType(tupleExpressions.get(i));
            if (!isAssignableTo(valueType, targetType)) {
                addStaticTypeError("Cannot assign value of type " + prettyPrintType(valueType) + " to variable of type " + prettyPrintType(targetType), rightExpression);
                return false;
            }
            storeType(tupleExpressions.get(i), valueType);
        }

        // Fixed slots after the rest binding: anchored to the right of the value list.
        for (int j = 0; j < fixedAfter; j++) {
            int lhsIdx = restIndex + 1 + j;
            int rhsIdx = valueSize - fixedAfter + j;
            if (rhsIdx < 0 || rhsIdx >= valueSize) continue;
            ClassNode valueType = getType(valueExpressions.get(rhsIdx));
            ClassNode targetType = getType(tupleExpressions.get(lhsIdx));
            if (!isAssignableTo(valueType, targetType)) {
                addStaticTypeError("Cannot assign value of type " + prettyPrintType(valueType) + " to variable of type " + prettyPrintType(targetType), rightExpression);
                return false;
            }
            storeType(tupleExpressions.get(lhsIdx), valueType);
        }

        // Rest position: container type derived from the LUB of absorbed value types.
        int restFromIdx = Math.min(restIndex, valueSize);
        int restToIdx = Math.max(restFromIdx, valueSize - fixedAfter);
        Expression restExpr = tupleExpressions.get(restIndex);
        ClassNode elementType;
        if (restToIdx > restFromIdx) {
            elementType = getType(valueExpressions.get(restFromIdx));
            for (int k = restFromIdx + 1; k < restToIdx; k++) {
                elementType = lowestUpperBound(elementType, getType(valueExpressions.get(k)));
            }
        } else {
            // Rest absorbs zero values (e.g. `def (Integer a, List<Integer> *t, Integer b) = [1, 2]`).
            // Default to OBJECT_TYPE, but if the rest binder is typed with a single generic
            // argument, use that as the element type so `List<Integer> *t` doesn't get rejected
            // as `List<Object>` not assignable to `List<Integer>`.
            elementType = OBJECT_TYPE;
            if (restExpr instanceof Variable v) {
                ClassNode declared = v.getOriginType();
                if (declared != null && !ClassHelper.isDynamicTyped(declared) && !declared.equals(OBJECT_TYPE)) {
                    GenericsType[] gts = declared.getGenericsTypes();
                    if (gts != null && gts.length == 1) {
                        elementType = getCombinedBoundType(gts[0]);
                    }
                }
            }
        }
        // Generics can't take primitives; box (int → Integer) so List<Integer> matches.
        elementType = ClassHelper.getWrapper(elementType);
        ClassNode restType = GenericsUtils.makeClassSafeWithGenerics(LIST_TYPE, new GenericsType(elementType));
        if (!checkRestAssignability(restExpr, restType, rightExpression)) return false;
        storeType(restExpr, restType);

        return true;
    }

    private boolean typeCheckRestAgainstDeclaredType(final TupleExpression tuple, final Expression rightExpression) {
        ClassNode rhsType = inferredOrDeclaredType(rightExpression);
        ClassNode elementType = inferComponentType(rhsType, int_TYPE);
        if (elementType == null) {
            // Non-indexable RHS — let positional surface the existing rejection.
            return typeCheckMultipleAssignmentPositional(tuple, rightExpression);
        }

        List<Expression> tupleExpressions = tuple.getExpressions();
        int tupleSize = tupleExpressions.size();
        int restIndex = restIndexOf(tuple);
        boolean tailRest = restIndex == tupleSize - 1;
        // Path B is now defined by capability, not class membership: anything with a resolvable
        // getAt(IntRange) participates. Probe and reuse the inferred slice type as the rest's
        // declared type so it matches the actual runtime return (BitSet → BitSet, String →
        // String, MyContainer → MyContainer, List<T>/T[] → List<T>, ...).
        ClassNode pathASliceType = inferRangeSliceType(rhsType);
        boolean pathA = pathASliceType != null;

        if (!tailRest && !pathA) {
            addStaticTypeError("Head or middle rest binding requires an indexable right-hand side; "
                    + prettyPrintType(rhsType) + " does not support getAt(IntRange)", rightExpression);
            return false;
        }

        // Non-rest positions all share the element type derived from getAt(int).
        for (int i = 0; i < tupleSize; i++) {
            if (i == restIndex) continue;
            ClassNode targetType = getType(tupleExpressions.get(i));
            if (!isAssignableTo(elementType, targetType)) {
                addStaticTypeError("Cannot assign value of type " + prettyPrintType(elementType) + " to variable of type " + prettyPrintType(targetType), rightExpression);
                return false;
            }
            storeType(tupleExpressions.get(i), elementType);
        }

        // Rest type tracks runtime dispatch:
        //   Path B     → the actual getAt(IntRange) return type (probed above).
        //   Stream RHS → Stream<T> (Path A, tail rest only — laziness + onClose preserved).
        //   Path C     → Iterator<T> (tail rest only).
        // Box primitives so generic containers match (e.g. List<Integer>, not List<int>).
        ClassNode restType;
        if (pathA) {
            restType = pathASliceType;
        } else if (GeneralUtils.isOrImplements(rhsType, STREAM_TYPE)) {
            restType = GenericsUtils.makeClassSafeWithGenerics(STREAM_TYPE,
                    new GenericsType(ClassHelper.getWrapper(elementType)));
        } else {
            restType = GenericsUtils.makeClassSafeWithGenerics(Iterator_TYPE,
                    new GenericsType(ClassHelper.getWrapper(elementType)));
        }
        Expression restExpr = tupleExpressions.get(restIndex);
        if (!checkRestAssignability(restExpr, restType, rightExpression)) return false;
        storeType(restExpr, restType);

        return true;
    }

    /**
     * GEP-20 typed rest support: when the user pins a type on a rest binder
     * ({@code def (h, List<Integer> *t) = list}), verify that the runtime container type
     * (derived from RHS shape and Path B/C selection) is assignable to it. Untyped rest
     * binders ({@code originType == dynamicType}) skip the check.
     */
    private boolean checkRestAssignability(final Expression restExpr, final ClassNode inferredRestType, final Expression rightExpression) {
        if (!(restExpr instanceof Variable v)) return true;
        ClassNode declared = v.getOriginType();
        if (declared == null || ClassHelper.isDynamicTyped(declared) || declared.equals(OBJECT_TYPE)) return true;
        if (!isAssignableTo(inferredRestType, declared)) {
            addStaticTypeError("Cannot assign rest value of type " + prettyPrintType(inferredRestType)
                    + " to variable of type " + prettyPrintType(declared), rightExpression);
            return false;
        }
        return true;
    }

    /**
     * Build a synthesized ListExpression of {@code rhs.getAt(i)} accesses, one per LHS slot,
     * tagged with the inferred element type. Used by {@link #typeCheckMultipleAssignmentPositional}
     * when the RHS isn't a literal list/range/Tuple-typed expression. Returns the original
     * RHS unchanged if its static type doesn't support {@code getAt(int)}.
     */
    private Expression synthesizeIndexableRhs(final Expression leftExpression, final Expression rightExpression, final ClassNode rhsType) {
        ClassNode elementType = inferComponentType(rhsType, int_TYPE);
        if (elementType == null) return rightExpression;
        TupleExpression tuple = (TupleExpression) leftExpression;
        ListExpression synth = new ListExpression();
        synth.setSourcePosition(rightExpression);
        for (int i = 0; i < tuple.getExpressions().size(); i++) {
            Expression idxExpr = indexX(rightExpression, constX(i, true));
            idxExpr.putNodeMetaData(INFERRED_TYPE, elementType);
            synth.addExpression(idxExpr);
        }
        return synth;
    }

    private static int restIndexOf(final TupleExpression tuple) {
        List<Expression> tupleExpressions = tuple.getExpressions();
        for (int i = 0; i < tupleExpressions.size(); i++) {
            if (Boolean.TRUE.equals(tupleExpressions.get(i).getNodeMetaData(MultipleAssignmentMetadata.REST_BINDING))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * GEP-20 map-style destructuring under static checking. Handles both {@code MapExpression}
     * literal RHS and declared-type RHS:
     * <ul>
     *   <li>{@code Map<K, V>} (and subtypes) — binder type derived from the map's V generic.</li>
     *   <li>Bean / class with declared properties — resolved via STC's existing property lookup.</li>
     *   <li>{@code GroovyObject} / dynamic — STC reports the standard "No such property" error
     *       for keys that aren't statically declared (matches GEP failure-modes table for the
     *       static case).</li>
     * </ul>
     */
    private boolean typeCheckMultipleAssignmentMapStyle(final Expression leftExpression, final Expression rightExpression) {
        if (rightExpression instanceof MapExpression mapExpr) {
            return typeCheckMapStyleAgainstMapLiteral((TupleExpression) leftExpression, mapExpr, rightExpression);
        }
        // Any RHS with a statically-resolvable type (variable, parameter, method call,
        // closure invocation, constant) routes through the declared-type path so STC's
        // property-resolution machinery can resolve the map keys against it.
        return typeCheckMapStyleAgainstDeclaredType((TupleExpression) leftExpression, rightExpression);
    }

    private boolean typeCheckMapStyleAgainstMapLiteral(final TupleExpression tuple, final MapExpression mapExpr, final Expression rightExpression) {
        // Build key→value lookup from constant-key entries; non-constant keys are skipped
        // so the binder falls through to the missing-key path (Object).
        Map<String, Expression> rhsByKey = new HashMap<>();
        for (MapEntryExpression entry : mapExpr.getMapEntryExpressions()) {
            if (entry.getKeyExpression() instanceof ConstantExpression key) {
                rhsByKey.put(String.valueOf(key.getValue()), entry.getValueExpression());
            }
        }
        for (Expression e : tuple.getExpressions()) {
            String mapKey = e.getNodeMetaData(MultipleAssignmentMetadata.MAP_KEY);
            Expression valueExpr = rhsByKey.get(mapKey);
            ClassNode targetType = getType(e);
            if (valueExpr != null) {
                ClassNode valueType = getType(valueExpr);
                if (!isAssignableTo(valueType, targetType)) {
                    addStaticTypeError("Cannot assign value of type " + prettyPrintType(valueType) + " to variable of type " + prettyPrintType(targetType), rightExpression);
                    return false;
                }
                storeType(e, valueType);
            } else {
                // Missing key — runtime semantics give null. Store Object as inferred type so
                // any read uses the broadest type; declared types on binders are preserved.
                storeType(e, OBJECT_TYPE);
            }
        }
        return true;
    }

    private boolean typeCheckMapStyleAgainstDeclaredType(final TupleExpression tuple, final Expression rightExpression) {
        ClassNode rhsType = inferredOrDeclaredType(rightExpression);

        // Map<K, V> RHS: every binder resolves to V. STC won't complain about static "missing keys"
        // because Map keys aren't statically known.
        if (isOrImplements(rhsType, MAP_TYPE)) {
            ClassNode parameterized = rhsType.equals(MAP_TYPE) ? rhsType : GenericsUtils.parameterizeType(rhsType, MAP_TYPE);
            GenericsType[] gts = parameterized.getGenericsTypes();
            ClassNode valueType = (gts != null && gts.length == 2) ? getCombinedBoundType(gts[1]) : OBJECT_TYPE;
            for (Expression e : tuple.getExpressions()) {
                ClassNode targetType = getType(e);
                if (!isAssignableTo(valueType, targetType)) {
                    addStaticTypeError("Cannot assign value of type " + prettyPrintType(valueType) + " to variable of type " + prettyPrintType(targetType), rightExpression);
                    return false;
                }
                storeType(e, valueType);
            }
            return true;
        }

        // Bean / GroovyObject / arbitrary class RHS: resolve each MAP_KEY as a property on the
        // RHS's static type. STC's normal property-resolution path handles bean accessors and
        // surfaces "No such property" errors for keys that aren't statically declared.
        boolean ok = true;
        for (Expression e : tuple.getExpressions()) {
            String mapKey = e.getNodeMetaData(MultipleAssignmentMetadata.MAP_KEY);
            PropertyExpression pexp = new PropertyExpression(rightExpression, mapKey);
            pexp.setSourcePosition(e);
            visitPropertyExpression(pexp); // resolves type or records "No such property"
            ClassNode resolvedType = getType(pexp);
            ClassNode targetType = getType(e);
            if (resolvedType != null && !isAssignableTo(resolvedType, targetType)) {
                addStaticTypeError("Cannot assign value of type " + prettyPrintType(resolvedType) + " to variable of type " + prettyPrintType(targetType), rightExpression);
                ok = false;
                continue;
            }
            storeType(e, resolvedType != null ? resolvedType : OBJECT_TYPE);
        }
        return ok;
    }

    private ClassNode adjustTypeForSpreading(final ClassNode rightExpressionType, final Expression leftExpression) {
        // given "list*.foo = 100" or "map*.value = 100", then the assignment must be checked against [100], not 100
        if (leftExpression instanceof PropertyExpression && ((PropertyExpression) leftExpression).isSpreadSafe()) {
            return extension.buildListType(rightExpressionType);
        }
        return rightExpressionType;
    }

    private boolean addedReadOnlyPropertyError(final Expression expr) {
        // if expr is of READONLY_PROPERTY_RETURN type, then it means we are on a missing property
        if (expr.getNodeMetaData(READONLY_PROPERTY) == null) return false;
        String name;
        if (expr instanceof VariableExpression) {
            name = ((VariableExpression) expr).getName();
        } else {
            name = ((PropertyExpression) expr).getPropertyAsString();
        }
        addStaticTypeError("Cannot set read-only property: " + name, expr);
        return true;
    }

    private void addPrecisionErrors(final ClassNode leftRedirect, final ClassNode lhsType, final ClassNode rhsType, final Expression rightExpression) {
        if (isNumberType(leftRedirect)) {
            if (isNumberType(rhsType) && checkPossibleLossOfPrecision(leftRedirect, rhsType, rightExpression)) {
                addStaticTypeError("Possible loss of precision from " + prettyPrintType(rhsType) + " to " + prettyPrintType(lhsType), rightExpression);
            }
            return;
        }
        if (!leftRedirect.isArray()) return;
        // left type is an array, check the right component types
        ClassNode leftItemType = leftRedirect.getComponentType();
        if (rhsType.redirect().isArray()) {
            ClassNode rightItemType = rhsType.redirect().getComponentType();
            if (!checkCompatibleAssignmentTypes(leftItemType, rightItemType)) {
                addStaticTypeError("Cannot assign value of type " + prettyPrintType(rightItemType) + " into array of type " + prettyPrintType(lhsType), rightExpression);
            }
        } else if (rightExpression instanceof ListExpression) {
            for (Expression expression : ((ListExpression) rightExpression).getExpressions()) {
                ClassNode rightItemType = getType(expression);
                if (leftItemType.isArray() && expression instanceof ListExpression) { // GROOVY-8566
                    addPrecisionErrors(leftItemType.redirect(), leftItemType, rightItemType, expression);
                    addListAssignmentConstructorErrors(leftItemType.redirect(), leftItemType, rightItemType, expression, expression);
                } else if (!checkCompatibleAssignmentTypes(leftItemType, rightItemType)
                        && !(isNullConstant(expression) && !isPrimitiveType(leftItemType))) {
                    addStaticTypeError("Cannot assign value of type " + prettyPrintType(rightItemType) + " into array of type " + prettyPrintType(lhsType), rightExpression);
                }
            }
        }
    }

    private void addListAssignmentConstructorErrors(final ClassNode leftRedirect, final ClassNode leftExpressionType, final ClassNode inferredRightExpressionType, final Expression rightExpression, final Expression assignmentExpression) {
        ClassNode concreteType;
        List<Expression> expressions = ((ListExpression) rightExpression).getExpressions();
        if (implementsInterfaceOrIsSubclassOf((concreteType = ArrayList_TYPE), leftRedirect)
                || implementsInterfaceOrIsSubclassOf((concreteType = LinkedHashSet_TYPE), leftRedirect)
                || (concreteType = literalDefaultImplementation(leftRedirect, rightExpression)) != null) {
            // GROOVY-11309: (? super ArrayList or LinkedHashSet) x = [ ]
            // GROOVY-12643: (SortedSet, NavigableSet, Queue, Deque or BlockingQueue) x = [ ]
            if (expressions.isEmpty()) { // skip SBA.createList for empty
                rightExpression.putNodeMetaData(DIRECT_METHOD_CALL_TARGET,
                    concreteType.getDeclaredConstructor(Parameter.EMPTY_ARRAY));
            }
        } else if (isWildcardLeftHandSide(leftRedirect) && !isClassType(leftRedirect)) {
            // GROOVY-6802, GROOVY-6803: ([Bb]oolean or String) x = [ ]
        } else if (isCopyableCollectionType(leftRedirect)) {
            // GROOVY-12643: (LinkedList, Vector, ...) x = [ ] copies the elements
        } else if (leftRedirect.isArray() || !leftRedirect.isAbstract()) {
            // if left type is not a list but right type is a list, then we're in the case of a groovy
            // constructor type : Dimension d = [100,200]
            // In that case, more checks can be performed
            ClassNode[] types = getArgumentTypes(args(expressions));
            MethodNode constructor = checkGroovyStyleConstructor(leftRedirect, types, assignmentExpression);
            if (constructor != null) {
                rightExpression.putNodeMetaData(DIRECT_METHOD_CALL_TARGET, constructor);
            }
        } else if (implementsInterfaceOrIsSubclassOf(inferredRightExpressionType, LIST_TYPE)
                && !implementsInterfaceOrIsSubclassOf(inferredRightExpressionType, leftRedirect)
                && !extension.handleIncompatibleAssignment(leftExpressionType, inferredRightExpressionType, assignmentExpression)) {
            addAssignmentError(leftExpressionType, inferredRightExpressionType, assignmentExpression);
        }
    }

    private void addMapAssignmentConstructorErrors(final ClassNode leftRedirect, final Expression leftExpression, final MapExpression rightExpression) {
        if (implementsInterfaceOrIsSubclassOf(LinkedHashMap_TYPE, leftRedirect)
                || literalDefaultImplementation(leftRedirect, rightExpression) != null) {
            // GROOVY-11309: (? super LinkedHashMap) x = map literal
            // GROOVY-12643: (SortedMap, NavigableMap or ConcurrentMap) x = map literal
        } else if (isWildcardLeftHandSide(leftRedirect) && !isClassType(leftRedirect)) {
            // GROOVY-6802, GROOVY-6803: [Bb]oolean or String target
        } else {
            // groovy constructor shorthand: T t = [x:1, y:2]
            ClassNode[] argTypes = {getType(rightExpression)};
            checkGroovyStyleConstructor(leftRedirect, argTypes, rightExpression);
            // perform additional type checking on arguments
            checkGroovyConstructorMap(leftExpression, leftRedirect, rightExpression);
        }
    }

    private static final String TARGET_TYPED = "_TARGET_TYPED";

    private static final String DEF_INITIALIZER = "_DEF_INITIALIZER";

    private void checkTypeGenerics(final ClassNode leftExpressionType, final ClassNode rightExpressionType, final Expression rightExpression) {
        if (!leftExpressionType.isUsingGenerics()
                || rightExpression instanceof ClosureExpression // GROOVY-10277
                || (rightExpression instanceof ConstructorCallExpression && ((ConstructorCallExpression) rightExpression).isUsingAnonymousInnerClass()) // GROOVY-12319
                || isNullConstant(rightExpression) || UNKNOWN_PARAMETER_TYPE.equals(rightExpressionType)) {
            return;
        }
        ClassNode right = wrapTypeIfNecessary(rightExpressionType);
        if (hasIncompatibleGenerics(leftExpressionType, right)) {
            if (isTypedByTarget(leftExpressionType, right, rightExpression)) {
                rightExpression.setNodeMetaData(TARGET_TYPED, leftExpressionType); // the expression has the type of its target
            } else if (!(rightExpressionType.isDerivedFrom(CLOSURE_TYPE) && isSAMType(leftExpressionType)
                    && isClosureCoercibleToSAM(leftExpressionType, rightExpressionType))) { // GROOVY-12588
                addStaticTypeError("Incompatible generic argument types. Cannot assign " + prettyPrintType(rightExpressionType) + " to: " + prettyPrintType(leftExpressionType), rightExpression);
            }
        } else if (GenericsUtils.hasUnresolvedGenerics(right) && !GenericsUtils.hasUnresolvedGenerics(leftExpressionType)
                && isTypedByTarget(leftExpressionType, right, rightExpression)) {
            // a type parameter that the arguments left open takes its type from the target
            rightExpression.setNodeMetaData(TARGET_TYPED, leftExpressionType);
        }
    }

    private static boolean hasIncompatibleGenerics(final ClassNode targetType, final ClassNode type) {
        // A type variable is not "missing" generics: its bound is known.
        // Raw types and uninferred diamonds still skip the check.
        boolean unresolved = missesGenericsTypes(type);
        boolean incompatible = !unresolved && (
                !GenericsUtils.buildWildcardType(targetType).isCompatibleWith(type)
                || concreteArgumentContainsWildcard(targetType, type)
                || typeVariableArgumentGetsWildcard(targetType, type)
                || upperBoundEscapes(targetType, type));
        boolean typeVariableEscapes = unresolved && (typeVariableBoundEscapes(targetType, type)
                || concreteArgumentContainsWildcard(targetType, type)
                || upperBoundEscapes(targetType, type));
        return incompatible || typeVariableEscapes;
    }

    /**
     * Whether an expression whose own type does not fit the target is typed by the target:
     * a call of a generic method or a spread expression, in an assignment or return context.
     */
    private boolean isTypedByTarget(final ClassNode targetType, final ClassNode type, final Expression expression) {
        return isApplicableForTargetType(targetType, expression)
                || isSpreadApplicableForTargetType(targetType, type, expression);
    }

    /**
     * A spread expression such as {@code list*.getClass()} or {@code list*.name} makes a new
     * list, so in an assignment or return context its element type is taken from the target,
     * as it is for {@code list.collect { it.getClass() }}. The expression is accepted when the
     * type of its elements fits the type argument of the target.
     */
    private boolean isSpreadApplicableForTargetType(final ClassNode targetType, final ClassNode spreadType, final Expression expression) {
        boolean spread = expression instanceof MethodCallExpression ? ((MethodCallExpression) expression).isSpreadSafe()
                : expression instanceof PropertyExpression && ((PropertyExpression) expression).isSpreadSafe();
        if (!spread || !LIST_TYPE.equals(spreadType)) return false;
        GenericsType[] elementTypes = spreadType.getGenericsTypes();
        if (elementTypes == null || elementTypes.length != 1 || elementTypes[0].isWildcard() || elementTypes[0].isPlaceholder()) return false;
        if (!LIST_TYPE.equals(targetType) && !implementsInterfaceOrIsSubclassOf(LIST_TYPE, targetType)) return false;

        ClassNode declared = LIST_TYPE.redirect();
        ClassNode viewed = LIST_TYPE.equals(targetType) ? declared : GenericsUtils.parameterizeType(declared, targetType);
        Map<GenericsTypeName, GenericsType> connections = new HashMap<>();
        extractGenericsConnections(connections, targetType, viewed);
        GenericsType expected = connections.get(new GenericsTypeName(declared.getGenericsTypes()[0].getName()));
        if (expected == null || expected.isWildcard() || expected.isPlaceholder()) return false;

        ClassNode elementType = wrapTypeIfNecessary(elementTypes[0].getType());
        return typeCheckMethodArgumentWithGenerics(expected.getType(), elementType, false)
                && isSubtypeWithoutConversion(elementTypes[0].getType(), expected.getType())
                && !hasIncompatibleGenerics(expected.getType(), elementType);
    }

    /**
     * Whether a value of {@code type} is a {@code target} as it is. A value given a type argument
     * from the target is stored as it is, so it is not converted as an assigned value may be, such
     * as an {@code int} to a {@code Long} or a {@code GString} to a {@code String}.
     */
    private static boolean isSubtypeWithoutConversion(final ClassNode type, final ClassNode target) {
        if (type.isArray() && target.isArray()) { // Integer[] is a Number[], but not a Long[]; int[] is only an int[]
            ClassNode typeComponent = type.getComponentType(), targetComponent = target.getComponentType();
            if (isPrimitiveType(typeComponent) || isPrimitiveType(targetComponent)) return typeComponent.equals(targetComponent);
            return isSubtypeWithoutConversion(typeComponent, targetComponent);
        }
        if (type.isArray() || target.isArray() || target.isGenericsPlaceHolder()) return true; // checked elsewhere
        return implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(type), wrapTypeIfNecessary(target));
    }

    /**
     * A call of a generic method in an assignment or return context takes its type arguments
     * from the target type as well as from the arguments (JLS 18.5.2), so that
     * {@code List<Class<?>> list = Collections.singletonList(x.getClass())} is accepted although
     * the arguments alone give {@code List<Class<? extends String>>}. The call is accepted when
     * the type parameters that the target determines keep their bounds and every argument fits
     * its parameter with them.
     */
    private boolean isApplicableForTargetType(final ClassNode targetType, final Expression call) {
        if (!(call instanceof MethodCall) || (call instanceof MethodCallExpression && ((MethodCallExpression) call).isUsingGenerics())) return false;
        MethodNode method = call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        if (method == null) return false;
        List<ClassNode> argumentTypes = new ArrayList<>();
        List<Expression> arguments = new ArrayList<>(InvocationWriter.makeArgumentList(((MethodCall) call).getArguments()).getExpressions());
        if (method instanceof ExtensionMethodNode) {
            if (!(call instanceof MethodCallExpression)) return false;
            Expression receiver = ((MethodCallExpression) call).getObjectExpression();
            method = ((ExtensionMethodNode) method).getExtensionMethodNode();
            arguments.add(0, receiver);
        }
        GenericsType[] typeParameters = method.getGenericsTypes();
        ClassNode returnType = method.getReturnType();
        if (typeParameters == null || typeParameters.length == 0 || !GenericsUtils.hasUnresolvedGenerics(returnType)) return false;
        Set<String> names = new HashSet<>();
        for (GenericsType tp : typeParameters) names.add(tp.getName());
        // only the type parameters of the method may take their type from the target
        Set<String> used = new HashSet<>();
        collectTypeVariableNames(returnType, used);
        if (!names.containsAll(used)) return false;

        ClassNode viewed = returnType;
        if (!returnType.equals(targetType)) {
            if (!implementsInterfaceOrIsSubclassOf(returnType, targetType)) return false;
            viewed = GenericsUtils.parameterizeType(returnType, targetType);
        }
        Map<GenericsTypeName, GenericsType> connections = new HashMap<>();
        extractGenericsConnections(connections, targetType, viewed);
        connections.keySet().removeIf(name -> !names.contains(name.getName()));
        for (Map.Entry<GenericsTypeName, GenericsType> entry : connections.entrySet()) {
            GenericsType value = entry.getValue();
            if (value.isWildcard()) { // take "? extends B" or "? super B" as B
                ClassNode bound = value.getLowerBound() != null ? value.getLowerBound()
                        : value.getUpperBounds() != null ? value.getUpperBounds()[0] : OBJECT_TYPE;
                entry.setValue(bound.asGenericsType());
            }
        }
        if (connections.isEmpty()) return false;

        if (!keepsBounds(typeParameters, connections)) return false; // the target must keep each type parameter within its bounds
        // a wildcard taken as its bound must still fit the target where the type parameter is
        // nested in an invariant type argument, as T is in List<List<T>>
        ClassNode instantiated = applyGenericsContext(connections, viewed);
        if (!GenericsUtils.hasUnresolvedGenerics(instantiated) && hasIncompatibleGenerics(targetType, instantiated)) return false;

        Parameter[] parameters = method.getParameters();
        int n = arguments.size();
        // a method with no parameters, such as Map.Entry.comparingByKey(), takes its type arguments from the target alone
        if (n != parameters.length && !isVargs(parameters)) return false;
        // the functional interface types that the target gives the method references of the call
        Map<MethodReferenceExpression, ClassNode> retargeted = new HashMap<>();
        for (int i = 0; i < n; i += 1) {
            Expression argument = arguments.get(i);
            ClassNode parameterType = parameters[Math.min(i, parameters.length - 1)].getOriginType();
            if (!GenericsUtils.hasUnresolvedGenerics(parameterType)) continue;
            boolean lastArg = i >= parameters.length - 1;
            if (lastArg && parameterType.isArray() && (n != parameters.length || !getType(argument).isArray())) {
                parameterType = parameterType.getComponentType();
            }
            parameterType = applyGenericsContext(connections, parameterType);
            if (isNullConstant(argument)) continue;
            if (argument instanceof ClosureExpression || argument instanceof LambdaExpression || argument instanceof MethodPointerExpression) {
                // a closure or lambda must return what the parameterized target expects
                ClassNode expected = null;
                ClassNode[] samParameterTypes = null;
                List<FunctorSignature> fitting = null;
                if (CLOSURE_TYPE.equals(parameterType)) {
                    GenericsType[] gts = parameterType.getGenericsTypes();
                    if (gts != null && gts.length == 1) expected = getCombinedBoundType(gts[0]);
                } else if (isSAMType(parameterType)) {
                    Tuple2<ClassNode[], ClassNode> sam = GenericsUtils.parameterizeSAM(parameterType);
                    expected = sam.getV2();
                    samParameterTypes = sam.getV1();
                    // the target gives the parameters of the SAM, so a closure, lambda or
                    // method reference must accept them
                    if (argument instanceof ClosureExpression closure && !acceptsParameters(closure, samParameterTypes)) return false;
                    if (argument instanceof MethodPointerExpression pointer) {
                        fitting = fittingSignatures(pointer, samParameterTypes);
                        if (fitting != null && fitting.isEmpty()) return false;
                        if (pointer instanceof MethodReferenceExpression reference && parameterType.isInterface()
                                && !GenericsUtils.hasUnresolvedGenerics(parameterType)) {
                            retargeted.put(reference, parameterType);
                        }
                    }
                }
                if (expected == null || GenericsUtils.hasUnresolvedGenerics(expected)) continue;
                ClassNode inferred = argument instanceof MethodPointerExpression ? getMethodPointerReturnType(argument) : getInferredReturnType(argument);
                // a method pointer to a method that returns its type parameter has no type of its own for what
                // it returns; the methods that fit give it
                boolean declared = inferred == null && fitting != null && !fitting.isEmpty()
                        && fitting.stream().allMatch(f -> f.returnType() != null);
                if (inferred == null && !declared) return false; // what the argument returns is not known
                // the reference was typed before the target gave the SAM's parameters, so the type
                // that each method that fits returns is taken from them; each must fit the target
                List<FunctorSignature> functors = declared ? fitting : fitting != null && fitting.size() > 1
                        && fitting.stream().anyMatch(f -> f.returnType() != null && GenericsUtils.hasUnresolvedGenerics(f.returnType()))
                        ? fitting : fitting != null && fitting.size() == 1 ? fitting : Collections.singletonList(null);
                for (FunctorSignature functor : functors) {
                    ClassNode actual = declared ? functor.returnType() : inferred;
                    if (functor != null) {
                        // a type parameter of the referenced method takes its type from the SAM's parameters
                        Map<GenericsTypeName, GenericsType> spec = new HashMap<>();
                        for (int j = 0; j < samParameterTypes.length; j += 1) {
                            if (samParameterTypes[j] != null) extractGenericsConnections(spec, samParameterTypes[j], functor.parameterTypeFor(j, samParameterTypes));
                        }
                        if (functor.returnType() != null && GenericsUtils.hasUnresolvedGenerics(functor.returnType())) {
                            ClassNode returned = applyGenericsContext(spec, functor.returnType());
                            if (!GenericsUtils.hasUnresolvedGenerics(returned)) actual = returned;
                        }
                        if (GenericsUtils.hasUnresolvedGenerics(actual)) actual = applyGenericsContext(spec, actual);
                    }
                    if (functor != null && functor.typeParameters() != null && GenericsUtils.hasUnresolvedGenerics(actual)) {
                        // a type parameter that the SAM's parameters leave open takes its type from what the SAM returns
                        Map<GenericsTypeName, GenericsType> returned = typeArgumentsFromTarget(functor.typeParameters(), actual, expected);
                        if (!keepsBounds(functor.typeParameters(), returned)) return false;
                        actual = applyGenericsContext(returned, actual);
                    }
                    if (argument instanceof MethodPointerExpression && GenericsUtils.hasUnresolvedGenerics(actual)) continue; // its parameters were checked
                    actual = wrapTypeIfNecessary(actual);
                    if (!isAssignableTo(actual, wrapTypeIfNecessary(expected)) || !isSubtypeWithoutConversion(actual, expected)
                            || (expected.isUsingGenerics() && (!GenericsUtils.buildWildcardType(expected).isCompatibleWith(actual)
                                || hasIncompatibleGenerics(expected, actual)))) return false;
                }
                continue;
            }
            ClassNode argumentType = wrapTypeIfNecessary(getType(argument));
            if (GenericsUtils.hasUnresolvedGenerics(parameterType)) {
                // a type parameter that the target does not determine was inferred from the arguments
                if (!isAssignableTo(argumentType, parameterType)) return false;
            } else if (!typeCheckMethodArgumentWithGenerics(parameterType, argumentType, lastArg)
                    || !isSubtypeWithoutConversion(argumentType, parameterType)
                    // a wildcard is not within the type argument that the target gives the parameter
                    || (!GenericsUtils.hasUnresolvedGenerics(argumentType)
                        && (concreteArgumentContainsWildcard(parameterType, argumentType) || upperBoundEscapes(parameterType, argumentType)))
                    // a nested generic call that its own arguments leave open
                    || (argument instanceof MethodCall && GenericsUtils.hasUnresolvedGenerics(argumentType)
                        && hasIncompatibleGenerics(parameterType, argumentType))) {
                // a nested generic call or spread expression is typed by the parameter in turn
                if (!isTypedByTarget(parameterType, argumentType, argument)) return false;
            }
        }
        // a method reference was visited before the target gave its functional interface type;
        // the method it calls is selected, and adapted if variadic, by the parameter types of
        // that type, as for a method reference that is assigned to it directly
        retargeted.forEach((reference, functionalType) -> {
            reference.putNodeMetaData(PARAMETER_TYPE, functionalType);
            reference.putNodeMetaData(CLOSURE_ARGUMENTS, GenericsUtils.parameterizeSAM(functionalType).getV1());
        });
        return true;
    }

    /**
     * The type arguments that {@code targetType} gives the type parameters named in {@code type},
     * a wildcard taken as its bound. Empty if {@code type} is not a {@code targetType}.
     */
    private static Map<GenericsTypeName, GenericsType> typeArgumentsFromTarget(final GenericsType[] typeParameters, final ClassNode type, final ClassNode targetType) {
        Map<GenericsTypeName, GenericsType> connections = new HashMap<>();
        ClassNode viewed = type;
        if (!type.isGenericsPlaceHolder() && !type.equals(targetType)) {
            if (!implementsInterfaceOrIsSubclassOf(type, targetType)) return connections;
            viewed = GenericsUtils.parameterizeType(type, targetType);
        }
        extractGenericsConnections(connections, targetType, viewed);
        Set<String> names = new HashSet<>();
        for (GenericsType tp : typeParameters) names.add(tp.getName());
        connections.keySet().removeIf(name -> !names.contains(name.getName()));
        connections.values().removeIf(GenericsType::isPlaceholder);
        for (Map.Entry<GenericsTypeName, GenericsType> entry : connections.entrySet()) {
            GenericsType value = entry.getValue();
            if (value.isWildcard()) {
                ClassNode bound = value.getLowerBound() != null ? value.getLowerBound()
                        : value.getUpperBounds() != null ? value.getUpperBounds()[0] : OBJECT_TYPE;
                entry.setValue(bound.asGenericsType());
            }
        }
        return connections;
    }

    /**
     * Whether each type parameter that {@code connections} gives a type argument is within its bounds.
     */
    private static boolean keepsBounds(final GenericsType[] typeParameters, final Map<GenericsTypeName, GenericsType> connections) {
        for (GenericsType tp : typeParameters) {
            GenericsType value = connections.get(new GenericsTypeName(tp.getName()));
            if (value == null || tp.getUpperBounds() == null) continue;
            for (ClassNode bound : applyGenericsContext(connections, tp.getUpperBounds())) {
                if (GenericsUtils.hasUnresolvedGenerics(bound) ? !isAssignableTo(value.getType(), bound)
                        : !typeCheckMethodArgumentWithGenerics(bound, value.getType(), false)) return false;
            }
        }
        return true;
    }

    /**
     * Whether each explicitly typed parameter of a closure or lambda accepts the type that the
     * SAM passes to it. A parameter whose type the target does not determine is not checked.
     */
    private static boolean acceptsParameters(final ClosureExpression closure, final ClassNode[] samParameterTypes) {
        Parameter[] parameters = closure.getParameters();
        if (parameters == null || parameters.length != samParameterTypes.length) return true;
        for (int i = 0; i < parameters.length; i += 1) {
            ClassNode samParameterType = samParameterTypes[i];
            if (parameters[i].isDynamicTyped() || samParameterType == null || GenericsUtils.hasUnresolvedGenerics(samParameterType)) continue;
            if (!isAssignableTo(wrapTypeIfNecessary(samParameterType), wrapTypeIfNecessary(parameters[i].getOriginType()))) return false;
        }
        return true;
    }

    /**
     * The type that a method pointer or method reference returns, from its type {@code Closure<R>}.
     */
    private ClassNode getMethodPointerReturnType(final Expression pointer) {
        ClassNode type = getType(pointer);
        if (!CLOSURE_TYPE.equals(type)) return null;
        GenericsType[] gts = type.getGenericsTypes();
        if (gts == null || gts.length != 1 || gts[0].isWildcard() || gts[0].isPlaceholder()) return null;
        return gts[0].getType();
    }

    private static boolean isRawType(final ClassNode type) {
        return type.getGenericsTypes() == null && type.redirect().getGenericsTypes() != null && !type.isGenericsPlaceHolder();
    }

    /**
     * Indicates whether {@code type} uses a type parameter of the class of {@code owner} whose
     * bound is a raw type, such as {@code T} of {@code Holder<T extends List>}. Substituting that
     * bound for a raw {@code owner} would give a raw bound, such as {@code Class<? extends List>},
     * where JLS 4.8 gives the erasure, {@code Class}.
     */
    private static boolean mentionsTypeParameterWithRawBound(final ClassNode type, final ClassNode owner) {
        Set<String> used = new HashSet<>();
        collectTypeVariableNames(type, used);
        for (GenericsType tp : owner.redirect().getGenericsTypes()) {
            if (!used.contains(tp.getName()) || tp.getUpperBounds() == null) continue;
            for (ClassNode bound : tp.getUpperBounds()) {
                if (!bound.isGenericsPlaceHolder() && bound.getGenericsTypes() == null
                        && bound.redirect().getGenericsTypes() != null) return true;
            }
        }
        return false;
    }

    private static void collectTypeVariableNames(final ClassNode type, final Set<String> names) {
        if (type == null) return;
        if (type.isArray()) {
            collectTypeVariableNames(type.getComponentType(), names);
        } else if (type.isGenericsPlaceHolder()) {
            names.add(type.getUnresolvedName());
        } else if (type.getGenericsTypes() != null) {
            for (GenericsType gt : type.getGenericsTypes()) {
                if (gt.isPlaceholder()) {
                    names.add(gt.getName());
                } else if (gt.isWildcard()) {
                    collectTypeVariableNames(gt.getLowerBound(), names);
                    if (gt.getUpperBounds() != null) for (ClassNode bound : gt.getUpperBounds()) collectTypeVariableNames(bound, names);
                } else {
                    collectTypeVariableNames(gt.getType(), names);
                }
            }
        }
    }

    private boolean hasGStringStringError(final ClassNode leftExpressionType, final ClassNode wrappedRHS, final Expression rightExpression) {
        if (isParameterizedWithString(leftExpressionType) && isParameterizedWithGStringOrGStringString(wrappedRHS)) {
            addStaticTypeError("You are trying to use a GString in place of a String in a type which explicitly declares accepting String. " +
                    "Make sure to call toString() on all GString values.", rightExpression);
            return true;
        }
        return false;
    }

    private static boolean isConstructorAbbreviation(final ClassNode leftType, final Expression rightExpression) {
        if (literalDefaultImplementation(leftType, rightExpression) != null
                || (rightExpression instanceof ListExpression && isCopyableCollectionType(leftType.redirect()))) {
            return false;
        }
        if (rightExpression instanceof ListExpression) {
            return !(ArrayList_TYPE.isDerivedFrom(leftType) || ArrayList_TYPE.implementsInterface(leftType)
                    || LinkedHashSet_TYPE.isDerivedFrom(leftType) || LinkedHashSet_TYPE.implementsInterface(leftType));
        }
        if (rightExpression instanceof MapExpression) {
            return !(LinkedHashMap_TYPE.isDerivedFrom(leftType) || LinkedHashMap_TYPE.implementsInterface(leftType));
        }
        return false;
    }

    private static final String MAP_VALUE_CONVERSION = "stc.mapValueConversion";
    private static final String WILDCARD_WRITE_TARGET = "stc.wildcardWriteTarget";
    private static final String WILDCARD_WRITE_KEY = "stc.wildcardWriteKey";
    private static final String SHARED_VARIABLE_WILDCARD = "stc.sharedVariableWildcard";

    /**
     * Returns the value type of the map written by a property or subscript assignment
     * when the value needs converting to it, or {@code null}. The property may be
     * one of a map delegate ({@code map.with { key = value }}).
     */
    private ClassNode mapValueTypeToConvertTo(final Expression lhs, final ClassNode valueType) {
        ClassNode mapType = null, keyType = STRING_TYPE;
        if (lhs instanceof PropertyExpression pexp) {
            mapType = getType(pexp.getObjectExpression());
        } else if (lhs instanceof VariableExpression vexp && vexp.getAccessedVariable() instanceof DynamicVariable) {
            Object owner = vexp.getNodeMetaData(StaticCompilationMetadataKeys.PROPERTY_OWNER);
            if (owner instanceof ClassNode ownerType) mapType = ownerType;
        } else if (lhs instanceof BinaryExpression subscript && isArrayOp(subscript.getOperation().getType())) {
            mapType = getType(subscript.getLeftExpression());
            keyType = getType(subscript.getRightExpression());
        }
        return mapType == null ? null : mapValueTypeToConvertTo(mapType, keyType, valueType);
    }

    /**
     * Tells whether a value converted to the map's value type for a property or subscript
     * write would change what kind of value it is, a boolean or a number becoming a
     * {@code String}, when that value type is not declared but inferred: the map is a
     * variable declared raw, {@code def} or {@code var}, and its type comes from the
     * value assigned to it ({@code Map m = [a: 'x']}). A {@code GString} written for a
     * {@code String}, or a number for another number type, keeps its kind.
     */
    private boolean changesKindForAnInferredValueType(final Expression lhs, final ClassNode valueType, final ClassNode mapValueType) {
        if (isStringType(mapValueType) ? implementsInterfaceOrIsSubclassOf(valueType, CHAR_SEQUENCE_TYPE)
                : implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(mapValueType), Number_TYPE)
                    && implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(valueType), Number_TYPE)) {
            return false;
        }
        Expression receiver = null;
        ClassNode keyType = STRING_TYPE;
        if (lhs instanceof PropertyExpression pexp) {
            receiver = pexp.getObjectExpression();
        } else if (lhs instanceof VariableExpression vexp && vexp.getAccessedVariable() instanceof DynamicVariable
                && vexp.getNodeMetaData(StaticCompilationMetadataKeys.PROPERTY_OWNER) instanceof ClassNode owner) {
            receiver = delegateReceiver(owner); // map.with { key = value }
        } else if (lhs instanceof BinaryExpression subscript) {
            receiver = subscript.getLeftExpression();
            keyType = getType(subscript.getRightExpression());
        }
        if (receiver instanceof VariableExpression vexp && !vexp.isThisExpression() && !vexp.isSuperExpression()) {
            Variable variable = findTargetVariable(vexp);
            // a parameter declared without a type, such as the "it" of map.with { it.k = v }, has the type the call gives it
            if (variable != null && !(variable instanceof DynamicVariable)
                    && !(variable instanceof Parameter && variable.isDynamicTyped())) {
                // the declared type converts the value, or it is inferred
                return mapValueTypeToConvertTo(variable.getOriginType(), keyType, valueType) == null;
            }
        }
        return false;
    }

    /**
     * Returns the receiver of the call, such as {@code map.with { ... }}, whose closure
     * argument encloses the current code and has the given type as its delegate.
     */
    private Expression delegateReceiver(final ClassNode delegateType) {
        for (TypeCheckingContext.EnclosingClosure enclosing : typeCheckingContext.getEnclosingClosureStack()) {
            ClosureExpression closure = enclosing.getClosureExpression();
            DelegationMetadata dmd = getDelegationMetadata(closure);
            if (dmd == null || dmd.getType() != delegateType) continue;
            for (Expression call : typeCheckingContext.getEnclosingMethodCalls()) {
                if (call instanceof MethodCallExpression mce && !mce.isImplicitThis()
                        && InvocationWriter.makeArgumentList(mce.getArguments()).getExpressions().contains(closure)) {
                    return mce.getObjectExpression();
                }
            }
        }
        return null;
    }

    /**
     * Type checks a write of a value to a map as the call {@code putAt(map, key, value)}.
     * Returns the map's value type when the value is accepted only by the {@code putAt}
     * whose {@link ClassTag} token the compiler supplies from that type: the value is not
     * of the type but converts to it. The upgrade of the write is treated as a
     * {@code @ClassTag} preemption, so the consent veto of
     * {@link CompilerConfiguration#isClassTagPreemptionDisabled()} keeps the write as it is.
     */
    private ClassNode mapValueTypeToConvertTo(final ClassNode mapType, final ClassNode keyType, final ClassNode valueType) {
        if (valueType == null || valueType == UNKNOWN_PARAMETER_TYPE || !isOrImplements(mapType, MAP_TYPE)
                || !ClassTagSupport.isPreemptionPossible(this)) {
            return null;
        }
        // the value type of the map, as a variable of that type would be declared
        GenericsType[] mapTypeArguments = GenericsUtils.parameterizeType(mapType, MAP_TYPE).getGenericsTypes();
        if (mapTypeArguments == null || mapTypeArguments.length != 2 || mapTypeArguments[1].isWildcard() || mapTypeArguments[1].isPlaceholder()) {
            return null;
        }
        ClassNode mapValueType = mapTypeArguments[1].getType();
        // the value is accepted for a variable of the value type; a value that is not a Class
        // is converted to a parameterized Class as to a raw one, so it has no type arguments to check
        if (!checkCompatibleAssignmentTypes(mapValueType, valueType, null, false)
                || (mapValueType.isUsingGenerics() && !missesGenericsTypes(valueType)
                    && !(isClassType(mapValueType) && !isClassType(valueType))
                    && !GenericsUtils.buildWildcardType(mapValueType).isCompatibleWith(wrapTypeIfNecessary(valueType)))) {
            return null;
        }
        ClassNode[] args = {keyType, valueType};
        for (MethodNode putAt : findMethod(mapType, "putAt", args)) {
            if (typeCheckMethodsWithGenerics(mapType, args, putAt)) return null; // the value is of the value type
        }
        // only the putAt whose token the compiler supplies accepts the value: it converts the value
        ClassTagSupport.ClassTagMatch tagged = ClassTagSupport.matchAdditive(this, List.of(Receiver.<String>make(mapType)), "putAt", args);
        if (tagged == null) return null;
        ClassNode[] taggedArgs = tagged.expandArgumentTypes(args);
        for (MethodNode putAt : findMethod(mapType.getPlainNodeReference(), "putAt", taggedArgs)) {
            if (typeCheckMethodsWithGenerics(mapType, taggedArgs, putAt)) return mapValueType;
        }
        return null;
    }

    /**
     * Wraps the value of an assignment in a cast to the value type of the map it is
     * written to; see {@link #mapValueTypeToConvertTo(ClassNode, ClassNode, ClassNode)}.
     */
    private static void convertMapValue(final BinaryExpression assignment, final ClassNode valueType) {
        Expression value = assignment.getRightExpression();
        CastExpression cast = castX(valueType, value);
        cast.setSourcePosition(value);
        cast.putNodeMetaData(INFERRED_TYPE, valueType);
        cast.putNodeMetaData(MAP_VALUE_CONVERSION, Boolean.TRUE);
        assignment.setRightExpression(cast);
    }

    /**
     * Checks assignment compatibility and reports any associated type errors.
     */
    protected void typeCheckAssignment(final BinaryExpression assignmentExpression, final Expression leftExpression, final ClassNode leftExpressionType, final Expression rightExpression, final ClassNode rightExpressionType) {
        if (leftExpression instanceof TupleExpression) {
            blockFinalFieldFlow(leftExpression);
            if (!typeCheckMultipleAssignmentAndContinue(leftExpression, rightExpression)) return;
        }

        // TODO: need errors for write-only too!
        if (addedReadOnlyPropertyError(leftExpression)) return;

        ClassNode rType = adjustTypeForSpreading(rightExpressionType, leftExpression);

        if (!checkCompatibleAssignmentTypes(leftExpressionType, rType, rightExpression)) {
            if (!extension.handleIncompatibleAssignment(leftExpressionType, rType, assignmentExpression)) {
                addAssignmentError(leftExpressionType, rightExpressionType, rightExpression);
            }
        } else {
            if (checkWildcardWriteTarget(assignmentExpression, leftExpression, rightExpression, rType)) return;
            ClassNode lTypeRedirect = leftExpressionType.redirect();
            addPrecisionErrors(lTypeRedirect, leftExpressionType, rType, rightExpression);
            if (rightExpression instanceof ListExpression) {
                addListAssignmentConstructorErrors(lTypeRedirect, leftExpressionType, rightExpressionType, rightExpression, assignmentExpression);
            } else if (rightExpression instanceof MapExpression) {
                addMapAssignmentConstructorErrors(lTypeRedirect, leftExpression, (MapExpression) rightExpression);
            }
            if (!hasGStringStringError(leftExpressionType, rType, rightExpression) && !isConstructorAbbreviation(leftExpressionType, rightExpression)) {
                checkTypeGenerics(leftExpressionType, rType, rightExpression);
            }
        }
    }

    /**
     * Validates map-style constructor arguments against writable properties.
     */
    protected void checkGroovyConstructorMap(final Expression receiver, final ClassNode receiverType, final MapExpression mapExpression) {
        for (MapEntryExpression entryExpression : mapExpression.getMapEntryExpressions()) {
            Expression keyExpression = entryExpression.getKeyExpression();
            if (!(keyExpression instanceof ConstantExpression)) {
                addStaticTypeError("Dynamic keys in map-style constructors are unsupported in static type checking", keyExpression);
            } else {
                String propName = keyExpression.getText();
                Set<ClassNode> propertyTypes = new HashSet<>();
                Expression valueExpression = entryExpression.getValueExpression();
                PropertyExpression dummyExpression = propX(varX("", receiverType), propName);
                dummyExpression.setSourcePosition(keyExpression);
                typeCheckingContext.pushEnclosingBinaryExpression(assignX(keyExpression, valueExpression, entryExpression));
                if (!existsProperty(dummyExpression, /*read*/false, new PropertyLookup(receiverType, propertyTypes::add))) {
                    typeCheckingContext.popEnclosingBinaryExpression();
                    addStaticTypeError("No such property: " + propName + " for class: " + prettyPrintTypeName(receiverType), keyExpression);
                } else if (isRecord(receiverType) || !addedReadOnlyPropertyError(dummyExpression)) { // GROOVY-11956
                    SetterInfo setterInfo = removeSetterInfo(keyExpression);
                    if (setterInfo != null) { // GROOVY-11451: select setter
                        ensureValidSetter(entryExpression, keyExpression, valueExpression, setterInfo);
                    }
                    ClassNode valueType = getType(valueExpression);
                    BinaryExpression kv = typeCheckingContext.popEnclosingBinaryExpression();
                    if (propertyTypes.stream().noneMatch(targetType -> checkCompatibleAssignmentTypes(targetType, getResultType(targetType, ASSIGN, valueType, kv), valueExpression))) {
                        ClassNode targetType = propertyTypes.isEmpty() ? VOID_TYPE : newUnionTypeClassNode(propertyTypes);
                        if (!extension.handleIncompatibleAssignment(targetType, valueType, entryExpression)) {
                            addAssignmentError(targetType, valueType, entryExpression);
                        }
                    }
                }
            }
        }
    }

    private static boolean isRecord(final ClassNode node) {
        return node.isRecord() || !node.getAnnotations(RecordTypeASTTransformation.MY_TYPE).isEmpty();
    }

    /**
     * Indicates whether the inferred type still contains unresolved placeholder generics.
     */
    @Deprecated(forRemoval = true, since = "4.0.0")
    protected static boolean hasRHSIncompleteGenericTypeInfo(final ClassNode inferredRightExpressionType) {
        boolean replaceType = false;
        GenericsType[] genericsTypes = inferredRightExpressionType.getGenericsTypes();
        if (genericsTypes != null) {
            for (GenericsType genericsType : genericsTypes) {
                if (genericsType.isPlaceholder()) {
                    replaceType = true;
                    break;
                }
            }
        }
        return replaceType;
    }

    /**
     * Checks that a constructor style expression is valid regarding the number
     * of arguments and the argument types.
     *
     * @param node      the class node for which we will try to find a matching constructor
     * @param arguments the constructor arguments
     */
    protected MethodNode checkGroovyStyleConstructor(final ClassNode node, final ClassNode[] arguments, final ASTNode origin) {
        if (isObjectType(node)) {
            // we are facing a list expression assigned to a def, var, final or Object
            return null;
        }
        var constructors = findMethod(node, "<init>", node.isArray() ? new ClassNode[]{int_TYPE} : arguments);
        if (constructors.isEmpty()) {
            if (isBeingCompiled(node) && !node.isAbstract() && arguments.length == 1 && arguments[0].equals(LinkedHashMap_TYPE)) {
                // there will be a default hash map constructor added later
                return new ConstructorNode(Opcodes.ACC_PUBLIC, new Parameter[]{new Parameter(LinkedHashMap_TYPE, "args")}, ClassNode.EMPTY_ARRAY, GENERATED_EMPTY_STATEMENT);
            } else {
                addNoMatchingMethodError(node, "<init>", arguments, origin);
                return null;
            }
        } else if (constructors.size() > 1) {
            addStaticTypeError("Ambiguous constructor call " + prettyPrintTypeName(node) + toMethodParametersString("", arguments), origin);
            return null;
        }
        return constructors.get(0);
    }

    /**
     * Checks whether the property exists for the current access mode.
     */
    protected boolean existsProperty(final PropertyExpression pexp, final boolean checkForReadOnly) {
        return existsProperty(pexp, checkForReadOnly, null);
    }

    /**
     * Checks whether a property exists on the receiver, or on any of the possible receiver classes (found in the
     * temporary type information table)
     *
     * @param pexp     a property expression
     * @param readMode if true, look for property read, else for property set
     * @param visitor  if not null, when the property node is found, visit it with the provided visitor
     * @return true if the property is defined in any of the possible receiver classes
     */
    protected boolean existsProperty(final PropertyExpression pexp, final boolean readMode, final ClassCodeVisitorSupport visitor) {
        super.visitPropertyExpression(pexp);

        final String propertyName = pexp.getPropertyAsString();
        if (propertyName == null) return false;

        Expression objectExpression = pexp.getObjectExpression();
        // a private member of the declared type is reachable when flow typing narrows the variable
        ClassNode declaredType = getDeclaredReceiverType(objectExpression);
        if (objectExpression instanceof ConstructorCallExpression) {
            ClassNode rawType = getType(objectExpression).getPlainNodeReference();
            inferDiamondType((ConstructorCallExpression) objectExpression, rawType);
        }
        // enclosing excludes classes that skip STC
        Set<ClassNode> enclosingTypes = new LinkedHashSet<>();
        enclosingTypes.add(typeCheckingContext.getEnclosingClassNode());
        enclosingTypes.addAll(enclosingTypes.iterator().next().getOuterClasses());

        if (objectExpression instanceof ClassExpression) {
            if (propertyName.equals("this")) {
                // handle "Outer.this" for any level of nesting
                ClassNode outer = getType(objectExpression).getGenericsTypes()[0].getType();

                ClassNode found = null;
                if (outer.equals(typeCheckingContext.getEnclosingClassNode()) && !typeCheckingContext.isInStaticContext) {
                    found = outer; // "Type.this" within Type is "this"
                }
                for (ClassNode enclosingType : enclosingTypes) {
                    if (found != null) break;
                    if (!enclosingType.isStaticClass() && outer.equals(enclosingType.getOuterClass())) {
                        found = enclosingType;
                        break;
                    }
                }
                if (found != null) {
                    storeType(pexp, outer);
                    return true;
                }
            } else if (propertyName.equals("super")) {
                // GROOVY-8299: handle "Iface.super" for interface default methods
                ClassNode enclosingType = typeCheckingContext.getEnclosingClassNode();
                ClassNode accessingType = getType(objectExpression).getGenericsTypes()[0].getType();
                if (accessingType.isInterface()) {
                    // Traits keep the "implemented anywhere" check. A plain interface
                    // qualifier is validated in ResolveVisitor (GROOVY-12526); accepting
                    // the receiver here avoids "No such property: super".
                    if (!Traits.isTrait(accessingType) || enclosingType.implementsInterface(accessingType)) {
                        storeType(pexp, accessingType);
                        return true;
                    }
                }
                // "Outer.super" in a class nested in Outer: the superclass of the enclosing instance
                if (!accessingType.isInterface() && enclosingType.getOuterClasses().contains(accessingType)
                        && !typeCheckingContext.isInStaticContext && accessingType.getUnresolvedSuperClass() != null) {
                    storeType(pexp, accessingType.getUnresolvedSuperClass());
                    return true;
                }
                return false;
            }
        }

        final String isserName  = getGetterName(propertyName, Boolean.TYPE);
        final String getterName = getGetterName(propertyName);
        final String setterName = getSetterName(propertyName);

        // GROOVY-12589: "super.name" reads and writes through the accessors of the superclass,
        // as the code generators and dynamic Groovy do, even within the declaring class of the field
        boolean superReceiver = isSuperExpression(objectExpression) || isOuterSuperExpression(objectExpression);

        boolean foundGetterOrSetter = false;
        Set<ClassNode> handledTypes = new HashSet<>();
        List<Receiver<String>> receivers = new ArrayList<>();
        addReceivers(receivers, makeOwnerList(objectExpression), pexp.isImplicitThis());
        if (pexp.isImplicitThis()) { // GROOVY-12713: a copyWith block's recorder answers every name, so none after it is reached
            for (int i = 0, n = receivers.size(); i < n; i += 1) {
                if (receivers.get(i).getType().equals(COPY_WITH_RECORDER_TYPE)) {
                    receivers.subList(i, n).clear();
                    break;
                }
            }
        }

    on: for (Receiver<String> receiver : receivers) {
            ClassNode receiverType = receiver.getType();
            if (receiverType instanceof UnionTypeClassNode ut) {
                List<ClassNode> propertyTypes = new ArrayList<>();
                Consumer<ClassNode> add = t->propertyTypes.add(wrapTypeIfNecessary(t));
                for (ClassNode type : ut.getDelegates()) { // GROOVY-8965, GROOVY-10702
                    var copy = (PropertyExpression) pexp.transformExpression(ex -> ex);
                    copy.setObjectExpression(varX("_", type));
                    if (!existsProperty(copy, readMode, new PropertyLookup(type, add)))
                        continue on;
                }
                pexp.putNodeMetaData(INFERRED_TYPE, lowestUpperBound(propertyTypes));
                pexp.putNodeMetaData(DYNAMIC_RESOLUTION, Boolean.TRUE);
                return true;
            }
            // GROOVY-12534, GROOVY-12649: explicit spread (people*.name) reads each element, even
            // when the list, set or other iterable declares that property or an extension supplies it
            if (pexp.isSpreadSafe() && isOrImplements(receiverType, ITERABLE_TYPE)) {
                continue;
            }
            if (receiverType.isArray() && propertyName.equals("length")) {
                pexp.putNodeMetaData(READONLY_PROPERTY, Boolean.TRUE);
                storeType(pexp, int_TYPE);
                if (visitor != null) {
                    FieldNode length = new FieldNode("length", Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, int_TYPE, receiverType, null);
                    length.setDeclaringClass(receiverType);
                    visitor.visitField(length);
                }
                return true;
            }

            // in case of a lookup on java.lang.Class, look for instance methods on Class
            // in case of static property access, Type (static) and Class<Type> are tried
            boolean staticOnly = !receiver.isObject();
            // GROOVY-11367, GROOVY-11384, GROOVY-11387: entry before a non-public member
            boolean publicOnly = !staticOnly && isOrImplements(receiverType, MAP_TYPE);

            List<MethodNode> setters = new ArrayList<>(4);
            for (MethodNode method : findMethodsWithGenerated(wrapTypeIfNecessary(receiverType), setterName)) {
                if (method.getParameters().length == 1 && (!staticOnly || method.isStatic()) && (!publicOnly || method.isPublic())
                        // GROOVY-11319:
                        && isAccessibleAccessor(method, receiverType, declaredType, false, objectExpression)) {
                    setters.add(method);
                }
            }
            // GROOVY-11372:
            var loader = getSourceUnit().getClassLoader();
            var dgmSet = (TreeSet<MethodNode>) findDGMMethodsForClassNode(loader,            receiverType,  setterName);
            if (isPrimitiveType(receiverType)) findDGMMethodsForClassNode(loader, getWrapper(receiverType), setterName, dgmSet);
            for (MethodNode method : dgmSet) {
                if (method.getParameters().length == 1 && (!staticOnly || method.isStatic())) {
                    setters.add(method);
                }
            }

            var queue = new LinkedList<ClassNode>();
            queue.add(receiverType);
            if (isPrimitiveType(receiverType)) {
                queue.add(getWrapper(receiverType));
            } else if (receiverType.isInterface()) {
                queue.add(OBJECT_TYPE);//GROOVY-5585
            }
            boolean fieldHidden = false;
            while (!queue.isEmpty()) {
                ClassNode current = queue.remove();
                if (!handledTypes.add(current)) continue;

                FieldNode field = fieldHidden && !current.isInterface() ? null : current.getDeclaredField(propertyName);
                if (field != null && !field.isStatic() && !(pexp instanceof AttributeExpression) && !current.equals(receiverType)
                        && isInheritedPrivateMember(field.getModifiers(), field.getDeclaringClass())
                        // GROOVY-12600, GROOVY-12610, GROOVY-12626: static compilation uses the field directly from any class of its nest
                        && !isStaticDispatchScope() && isDynamicallyUnreachableThroughSubclass(field, receiverType, pexp, !readMode, false)
                        // GROOVY-12533: in a class nested in the declaring class, this.name is the field of the enclosing instance, or of this instance without one
                        && !(isThisExpression(objectExpression) && isNestedIn(typeCheckingContext.getEnclosingClassNode(), field.getDeclaringClass()))) {
                    field = null; // JLS 8.2: find the outer class's field, if any, as Outer.this.name
                    fieldHidden = true; // nor does the meta-class offer a field of a superclass that it hides; a getter or an interface constant it does
                }
                if (field == null) {
                    if (current.getSuperClass() != null)
                        queue.addFirst(current.getSuperClass());
                    Collections.addAll(queue, current.getInterfaces());
                }
                else field = allowStaticAccessToMember(field, staticOnly);

                // skip property/accessor checks for "x.@field"
                if (pexp instanceof AttributeExpression) {
                    if (field != null && storeField(field, pexp, receiver, visitor, !readMode)) {
                        return true;
                    }
                    continue;
                }

                if (field != null && publicOnly && !field.isPublic()
                        // GROOVY-11367, GROOVY-11402, GROOVY-11403:
                        && (!receiverType.equals(current) || !isThisExpression(objectExpression) || typeCheckingContext.getEnclosingClosure() != null)) {
                    field = null;
                }
                // skip property/accessor checks for "field", "this.field", "this.with { field }", etc. within the declaring class of the field
                else if (field != null && enclosingTypes.contains(current) && !superReceiver && storeField(field, pexp, receiver, visitor, !readMode)) {
                    return true;
                }
                // GROOVY-8283: accessible field shadows getter of super class; GROOVY-11381: inaccessible field stops the loop, so search supers for getter
                boolean checkUp = field != null && !hasAccessToMember(typeCheckingContext.getEnclosingClassNode(), field.getDeclaringClass(), field.getModifiers());

                MethodNode getter = getGetterMethod(current, isserName, checkUp);
                getter = allowStaticAccessToMember(getter, staticOnly);
                if (getter != null && !isAccessibleAccessor(getter, receiverType, declaredType, staticOnly, objectExpression)) {
                    getter = null; // a private isX that is not a member of the receiver leaves getX, as for dynamic Groovy
                }
                if (getter == null) {
                    getter = getGetterMethod(current, getterName, checkUp);
                    getter = allowStaticAccessToMember(getter, staticOnly);
                }
                if (getter == null && current.isRecord()) {
                    // GROOVY-12225: a precompiled record's component accessor is named for the
                    // component (e.g. "x()"), so there is no get/is getter and no PropertyNode
                    for (RecordComponentNode rcn : current.getRecordComponents()) {
                        if (rcn.getName().equals(propertyName)) {
                            getter = allowStaticAccessToMember(current.getDeclaredMethod(propertyName, Parameter.EMPTY_ARRAY), staticOnly);
                            break;
                        }
                    }
                }
                if (getter != null && ((publicOnly && (!getter.isPublic() || propertyName.equals("class") || propertyName.equals("empty")))
                        // GROOVY-11319:
                        || !isAccessibleAccessor(getter, receiverType, declaredType, staticOnly, objectExpression))) {
                    getter = null;
                }

                if (readMode && getter != null && visitor != null) visitor.visitMethod(getter);

                PropertyNode property = current.getProperty(propertyName);
                property = allowStaticAccessToMember(property, staticOnly);
                ClassNode setterReceiverType = receiverType;
                if (!readMode && setters.isEmpty() && current != receiverType && isTraitHelper(enclosingTypes.iterator().next()) && Traits.isTrait(current) && hasTraitCodeReceiver(pexp)) {
                    // GROOVY-12608: trait code inherits the static setter of a super trait
                    for (MethodNode method : current.getDeclaredMethods(setterName)) {
                        if (method.isStatic() && method.isPublic() && method.getParameters().length == 1) {
                            setters.add(method);
                            setterReceiverType = current;
                        }
                    }
                }
                // prefer explicit getter/setter for out-of-scope references
                if (property == null || !enclosingTypes.contains(current) || superReceiver) {
                    if (readMode) {
                        if (getter != null) {
                            ClassNode returnType = inferReturnTypeGenerics(receiverType, getter, ArgumentListExpression.EMPTY_ARGUMENTS);
                            if (isObjectType(returnType)) { // a sole implementation may have an inferred type
                                returnType = getCallReturnType(getter, objectExpression instanceof ClassExpression
                                        || (isThisExpression(objectExpression) && typeCheckingContext.isInStaticContext)); // "this" is the class
                            }
                            storeInferredTypeForPropertyExpression(pexp, returnType);
                            storeReceiverData(pexp, receiver);
                            storeTargetMethod(pexp, getter);
                            return true;
                        }
                    } else {
                        if (!setters.isEmpty() && (checkUp || setters.stream().map(MethodNode::getDeclaringClass).anyMatch(current::equals))) {
                            if (visitor != null) {
                                for (MethodNode setter : setters) {
                                    // visiting setter will not infer the property type since return type is void, so visit a dummy field instead
                                    FieldNode virtual = new FieldNode(propertyName, 0, setter.getParameters()[0].getOriginType(), current, null);
                                    virtual.setDeclaringClass(setter.getDeclaringClass());
                                    visitor.visitField(virtual);
                                }
                            }
                            BinaryExpression enclosingBinaryExpression = typeCheckingContext.getEnclosingBinaryExpression();
                            if (enclosingBinaryExpression != null) {
                                putSetterInfo(enclosingBinaryExpression.getLeftExpression(), new SetterInfo(setterReceiverType, setterName, setters));
                            }
                            storeReceiverData(pexp, receiver);
                            pexp.removeNodeMetaData(READONLY_PROPERTY);
                            return true;
                        } else if (getter != null && setters.isEmpty() && (field == null || field.isFinal()
                                || !isFieldAccessible(field, receiverType, pexp, receiver.getData(), true))) { // GROOVY-12290: inaccessible field cannot make the property writable
                            pexp.putNodeMetaData(READONLY_PROPERTY, Boolean.TRUE); // GROOVY-9127
                        }
                    }
                }

                if (property != null && storeProperty(property, pexp, receiver, visitor, !readMode)) return true;

                if (field != null && storeField(field, pexp, receiver, visitor, !readMode)) return true;

                foundGetterOrSetter = (foundGetterOrSetter || getter != null || !setters.isEmpty());
            }

            // GROOVY-5568, GROOVY-9115, GROOVY-9123: the property may be defined by an extension
            for (ClassNode dgmReceiver : isPrimitiveType(receiverType) ? new ClassNode[]{receiverType, getWrapper(receiverType)} : new ClassNode[]{receiverType}) {
                Set<MethodNode> methods = findDGMMethodsForClassNode(loader, dgmReceiver, getterName);
                for (MethodNode method : findDGMMethodsForClassNode(loader, dgmReceiver, isserName)) {
                    if (isPrimitiveBoolean(method.getReturnType())) methods.add(method);
                }
                if (!receiver.isObject()) {
                    // GROOVY-10820: ensure static extension when property accessed in static manner
                    methods.removeIf(method -> !((ExtensionMethodNode) method).isStaticExtension());
                }
                if (isUsingGenericsOrIsArrayUsingGenerics(dgmReceiver)) {
                    methods.removeIf(method -> // GROOVY-10075: "List<Integer>" vs "List<String>"
                        !typeCheckMethodsWithGenerics(dgmReceiver, ClassNode.EMPTY_ARRAY, method)
                    );
                }
                List<MethodNode> bestMethods = chooseBestMethod(dgmReceiver, methods, ClassNode.EMPTY_ARRAY);
                if (bestMethods.size() == 1) {
                    if (readMode) {
                        MethodNode getter = bestMethods.get(0);
                        if (visitor != null) {
                            visitor.visitMethod(getter);
                        }
                        ClassNode returnType = inferReturnTypeGenerics(dgmReceiver, getter, ArgumentListExpression.EMPTY_ARGUMENTS);
                        storeInferredTypeForPropertyExpression(pexp, returnType);
                        storeTargetMethod(pexp, getter);
                        return true;
                    } else if (setters.isEmpty()) { // GROOVY-11372
                        pexp.putNodeMetaData(READONLY_PROPERTY, Boolean.TRUE);
                    }
                }
            }

            // GROOVY-7996: check if receiver declares get(String), getProperty(String), propertyMissing(String) or $static_propertyMissing(String)
            if (pexp.isImplicitThis() && !receiverType.isArray() && !receiverType.isScriptBody() && !isPrimitiveType(getUnwrapper(receiverType))) {
                MethodNode mopMethod;
                if (readMode) {
                    Parameter[] name = {new Parameter(STRING_TYPE, "name")};
                    mopMethod = receiverType.getMethod("get", name);
                    if (mopMethod == null) mopMethod = receiverType.getMethod("getProperty", name);
                    if (mopMethod == null || mopMethod.isStatic() || mopMethod.isSynthetic()) mopMethod = receiverType.getMethod("propertyMissing", name);
                } else {
                    Parameter[] nameAndValue = {new Parameter(STRING_TYPE, "name"), new Parameter(OBJECT_TYPE, "value")};
                    mopMethod = receiverType.getMethod("set", nameAndValue);
                    if (mopMethod == null) mopMethod = receiverType.getMethod("setProperty", nameAndValue);
                    if (mopMethod == null || mopMethod.isStatic() || mopMethod.isSynthetic()) mopMethod = receiverType.getMethod("propertyMissing", nameAndValue);
                }
                if (mopMethod != null && !mopMethod.isStatic() && !mopMethod.isSynthetic()) {
                    pexp.putNodeMetaData(DYNAMIC_RESOLUTION, Boolean.TRUE);
                    pexp.removeNodeMetaData(DECLARATION_INFERRED_TYPE);
                    pexp.removeNodeMetaData(INFERRED_TYPE);
                    if (visitor != null)
                        visitor.visitMethod(mopMethod);
                    return true;
                }
            }

            // GROOVY-11401
            if (!staticOnly && isOrImplements(receiverType, MAP_TYPE)) break;
        }

        for (Receiver<String> receiver : receivers) {
            if (receiver.isObject()) {
                ClassNode receiverType = receiver.getType();
                ClassNode propertyType = getTypeForMapPropertyExpression(receiverType, pexp);
                if (propertyType != null) {
                    if (!readMode && !pexp.isSpreadSafe()) {
                        recordWildcardMapWriteTarget(receiverType, pexp);
                    }
                } else {
                    propertyType = getTypeForListPropertyExpression(receiverType, pexp);
                    if (propertyType == null)
                        propertyType = getTypeForSpreadExpression(receiverType, pexp);
                }
                if (propertyType == null)
                    continue;
                if (visitor != null) {
                    PropertyNode node = new PropertyNode(propertyName, Opcodes.ACC_PUBLIC, propertyType, receiverType, null, null, null);
                    node.setDeclaringClass(receiverType);
                    visitor.visitProperty(node);
                }
                storeReceiverData(pexp, receiver);
                storeType(pexp, propertyType);
                return true;
            }
        }

        if (isThisExpression(objectExpression) && !(pexp instanceof AttributeExpression)) { // this.@name is a field of this class
            Iterator<ClassNode> iter = enclosingTypes.iterator(); // first enclosing is "this" type
            ClassNode thisType = iter.next(); // an enum constant body has no enclosing instance either
            boolean staticOnly = hasNoEnclosingInstance(thisType) || typeCheckingContext.isInStaticContext;
            while (iter.hasNext()) {
                ClassNode outer = iter.next();
                // GROOVY-12511: an explicit "this.name" is the enclosing instance's property only where this
                // class extends the enclosing class, whose private accessor it does not inherit (JLS 8.2)
                if (!pexp.isImplicitThis() && !thisType.isDerivedFrom(outer)) {
                    staticOnly = staticOnly || hasNoEnclosingInstance(outer);
                    continue;
                }
                // GROOVY-7994, GROOVY-11198: try "this.propertyName" as "Outer.propertyName" or "Outer.this.propertyName"
                Expression outerThis = staticOnly ? classX(outer) : propX(classX(outer), "this");
                outerThis.putNodeMetaData("implicit outer this", Boolean.TRUE); // dispatched on "this"
                PropertyExpression pe = propX(outerThis, pexp.getProperty());
                if (existsProperty(pe, readMode, visitor)) {
                    pexp.copyNodeMetaData(pe);
                    return true;
                }
                staticOnly = staticOnly || hasNoEnclosingInstance(outer);
            }
        }

        return foundGetterOrSetter;
    }

    private static MethodNode getGetterMethod(final ClassNode classNode, final String getterName, final boolean searchSupers) {
        MethodNode getter = classNode.getGetterMethod(getterName, searchSupers);
        if (getter != null && (getter.getModifiers() & Opcodes.ACC_BRIDGE) != 0) getter = null; // GROOVY-11341
        return getter;
    }

    /**
     * Determines if a getter or setter may be used through property syntax. A
     * private accessor is reachable from every class of its nest (JLS 6.6.1),
     * but only through its own class, because private members are not
     * inherited (JLS 8.2). Its own class may also be the declared type of a
     * variable whose inferred type is a subclass, or, for a static accessor, a
     * class that encloses the receiver's class, see {@link #isStaticAccessorOfOuterClass}.
     *
     * @param classGetter whether the accessor is a getter read through a class, as in {@code Sub.name}
     */
    private boolean isAccessibleAccessor(final MethodNode accessor, final ClassNode receiverType, final ClassNode declaredType, final boolean classGetter, final Expression objectExpression) {
        ClassNode enclosingClass = typeCheckingContext.getEnclosingClassNode();
        ClassNode declaringClass = accessor.getDeclaringClass();
        if (!declaringClass.equals(receiverType) && !declaringClass.equals(declaredType)
                && isInheritedPrivateMember(accessor.getModifiers(), declaringClass)
                && !isStaticAccessorOfOuterClass(accessor, receiverType, enclosingClass, classGetter)
                && !(!accessor.isStatic() && (isReachableThroughNestedSubclass(declaringClass, receiverType, false) // GROOVY-12610
                        || isOwnMemberOfOtherObject(declaringClass, receiverType, objectExpression)))) {
            return false;
        }
        return hasAccessToMember(enclosingClass, declaringClass, accessor.getModifiers())
            || (accessor.isPrivate() && inSameNest(declaringClass, enclosingClass));
    }

    /**
     * Determines if a private instance member of {@code declaringClass} is used
     * on an object other than {@code this}, of the calling class or a subclass
     * of it, by a subclass in the nest of the declaring class. A member of
     * another object is that object's own, also in an inner subclass, which
     * finds the name on its enclosing instance only for itself.
     */
    private boolean isOwnMemberOfOtherObject(final ClassNode declaringClass, final ClassNode receiverType, final Expression objectExpression) {
        if (objectExpression == null || isThisExpression(objectExpression) || isSuperExpression(objectExpression)
                || objectExpression instanceof ClassExpression
                || objectExpression.getNodeMetaData("implicit outer this") != null
                || (objectExpression instanceof PropertyExpression pe && pe.getObjectExpression() instanceof ClassExpression
                    && "this".equals(pe.getPropertyAsString()))) {
            return false;
        }
        ClassNode enclosingClass = typeCheckingContext.getEnclosingClassNode();
        return !enclosingClass.equals(declaringClass) && enclosingClass.isDerivedFrom(declaringClass)
                && inSameNest(declaringClass, enclosingClass) && receiverType.isDerivedFrom(enclosingClass);
    }

    /**
     * Determines if dynamic Groovy reaches a static accessor of a class that
     * encloses the receiver's class, although the receiver does not inherit it:
     * the meta-class looks a property that the receiver lacks up on the outer
     * class. It does so for a getter read through the class, as in
     * {@code Sub.name}, from any class of the nest, and otherwise only where the
     * calling class is the receiver's class or a superclass of it, and is
     * nested in the accessor's class.
     */
    private static boolean isStaticAccessorOfOuterClass(final MethodNode accessor, final ClassNode receiverType, final ClassNode enclosingClass, final boolean classGetter) {
        if (!accessor.isStatic()) return false;
        ClassNode declaringClass = accessor.getDeclaringClass();
        if (classGetter) return isNestedIn(receiverType, declaringClass);
        return receiverType.isDerivedFrom(enclosingClass) && isNestedIn(enclosingClass, declaringClass);
    }

    /**
     * Determines if a private field or accessor of the given class, found on a
     * subclass, is out of reach because private members are not inherited
     * (JLS 8.2). The declaring class itself may still use it, as in dynamic
     * Groovy. A nested subclass then finds the outer class's member through its
     * enclosing instance, if it has one.
     */
    private boolean isInheritedPrivateMember(final int modifiers, final ClassNode declaringClass) {
        return Modifier.isPrivate(modifiers) && !declaringClass.equals(typeCheckingContext.getEnclosingClassNode());
    }

    /**
     * Determines if {@code type} is nested, at any depth, in {@code outer}.
     */
    private static boolean isNestedIn(final ClassNode type, final ClassNode outer) {
        for (ClassNode cn = type.getOuterClass(); cn != null; cn = cn.getOuterClass()) {
            if (cn.equals(outer)) return true;
        }
        return false;
    }

    private static boolean hasAccessToMember(final ClassNode accessor, final ClassNode receiver, final int modifiers) {
        if (Modifier.isPublic(modifiers)
                || accessor.equals(receiver)
                || accessor.getOuterClasses().contains(receiver)) {
            return true;
        }
        if (!Modifier.isPrivate(modifiers) && inSamePackage(accessor, receiver)) {
            return true;
        }
        if (Modifier.isProtected(modifiers) && accessor.isDerivedFrom(receiver)) {
            return true;
        }
        return false;
    }

    /**
     * Determines if the given type itself may be referenced from the accessor
     * (JLS 6.6.1): a member of an inaccessible type is out of reach no matter
     * what the member's own modifiers say, because resolving any reference to
     * the type fails first. A member type is accessible when its enclosing
     * type is and its own modifiers admit the accessor: a private one from
     * anywhere in the same nest, and a protected one from the same package or
     * from anywhere in the body of a subclass of the enclosing type (JLS 6.6.2).
     * <p>
     * The enclosing type of a precompiled member type is not known. A private
     * one is never accessible, because a nest lies within one source unit, so
     * it cannot be the nest of the accessor. A protected one is admitted without
     * the subclass check, which this method cannot make; its class file marks
     * it public, so the access cannot fail at run time. A package-private one
     * is accessible from the same package.
     */
    private static boolean hasAccessToClass(final ClassNode accessor, final ClassNode type) {
        int modifiers = type.getModifiers();
        ClassNode outer = type.getOuterClass();
        if (outer == null) {
            return Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)
                    || (!Modifier.isPrivate(modifiers) && inSamePackage(accessor, type));
        }
        if (!hasAccessToClass(accessor, outer)) {
            return false;
        }
        if (Modifier.isPublic(modifiers)) {
            return true;
        }
        if (Modifier.isPrivate(modifiers)) {
            return inSameNest(accessor, type);
        }
        if (inSamePackage(accessor, outer)) {
            return true;
        }
        if (Modifier.isProtected(modifiers)) {
            for (ClassNode cn = accessor; cn != null; cn = cn.getOuterClass()) {
                if (cn.isDerivedFrom(outer)) return true;
            }
        }
        return false;
    }

    private ClassNode getTypeForMultiValueExpression(final ClassNode compositeType, final Expression prop) {
        GenericsType[] gts = compositeType.getGenericsTypes();
        ClassNode itemType = (gts != null && gts.length == 1 ? getCombinedBoundType(gts[0]) : OBJECT_TYPE);

        List<ClassNode> propertyTypes = new ArrayList<>();
        if (existsProperty(propX(varX("_", itemType), prop), true, new PropertyLookup(itemType, propertyTypes::add))) {
            return extension.buildListType(propertyTypes.get(0));
        }
        return null;
    }

    private ClassNode getTypeForSpreadExpression(final ClassNode testClass, final PropertyExpression pexp) {
        if (pexp.isSpreadSafe()) {
            MethodCallExpression mce = callX(varX("_", testClass), "iterator");
            mce.setImplicitThis(false);
            mce.visit(this);
            ClassNode iteratorType = getType(mce);
            if (isOrImplements(iteratorType, Iterator_TYPE)) {
                return getTypeForMultiValueExpression(iteratorType, pexp.getProperty());
            }
        }
        return null;
    }

    private ClassNode getTypeForListPropertyExpression(final ClassNode testClass, final PropertyExpression pexp) {
        if (isOrImplements(testClass, LIST_TYPE)) {
            ClassNode listType = testClass.equals(LIST_TYPE) ? testClass
                    : GenericsUtils.parameterizeType(testClass, LIST_TYPE);
            return getTypeForMultiValueExpression(listType, pexp.getProperty());
        }
        return null;
    }

    private ClassNode getTypeForMapPropertyExpression(final ClassNode testClass, final PropertyExpression pexp) {
        if (isOrImplements(testClass, MAP_TYPE)) {
            ClassNode mapType = testClass.equals(MAP_TYPE) ? testClass
                    : GenericsUtils.parameterizeType(testClass, MAP_TYPE);
            GenericsType[] gts = mapType.getGenericsTypes();//<K,V> params
            if (gts == null || gts.length != 2) gts = new GenericsType[] {
                OBJECT_TYPE.asGenericsType(), OBJECT_TYPE.asGenericsType()
            };

            if (!pexp.isSpreadSafe()) {
                if (pexp.isImplicitThis() && isThisExpression(pexp.getObjectExpression()))
                    pexp.putNodeMetaData(DYNAMIC_RESOLUTION,Boolean.TRUE); // GROOVY-11387
                return getCombinedBoundType(gts[1]);
            } else {
                // map*.property syntax acts on Entry
                switch (pexp.getPropertyAsString()) {
                  case "key":
                    pexp.putNodeMetaData(READONLY_PROPERTY,Boolean.TRUE); // GROOVY-10326
                    return GenericsUtils.makeClassSafe0(LIST_TYPE, gts[0]);
                  case "value":
                    GenericsType v = gts[1];
                    if (!v.isWildcard()
                            && !Modifier.isFinal(v.getType().getModifiers())
                            && typeCheckingContext.isTargetOfEnclosingAssignment(pexp)) {
                        v = GenericsUtils.buildWildcardType(v.getType()); // GROOVY-10325
                    }
                    return GenericsUtils.makeClassSafe0(LIST_TYPE, v);
                  default:
                    addStaticTypeError("Spread operator on map only allows one of [key,value]", pexp);
                }
            }
        }
        return null;
    }

    /**
     * Filters search result to prevent access to instance members from a static
     * context.
     * <p>
     * Return null if the given member is not static, but we want to access in a
     * static way (staticOnly=true). If we want to access in a non-static way we
     * always return the member, since then access to static members and
     * non-static members is allowed.
     *
     * @return {@code member} or null
     */
    private <T> T allowStaticAccessToMember(final T member, final boolean staticOnly) {
        if (member == null || !staticOnly) return member;

        if (member instanceof List) {
            @SuppressWarnings("unchecked")
            T list = (T) ((List<MethodNode>) member).stream()
                    .map(m -> allowStaticAccessToMember(m, true))
                    .filter(Objects::nonNull).collect(Collectors.toList());
            return list;
        }

        boolean isStatic;
        if (member instanceof FieldNode) {
            isStatic = ((FieldNode) member).isStatic();
        } else if (member instanceof PropertyNode) {
            isStatic = ((PropertyNode) member).isStatic();
        } else { // assume member instanceof MethodNode
            isStatic = isStaticInContext((MethodNode) member);
        }
        return (isStatic ? member : null);
    }

    /**
     * Is the method called in a static or non-static manner?
     */
    private boolean isStaticInContext(final MethodNode method) {
        return method instanceof ExtensionMethodNode ? ((ExtensionMethodNode) method).isStaticExtension() : method.isStatic();
    }

    /**
     * Determines if the field can back the given property (or attribute)
     * expression: accessible by Java rules, or admitted by the receiver-type
     * leniency (GROOVY-7300, GROOVY-11358) that models dynamic Groovy's
     * permissive private access. Since GROOVY-12290 (private) and GROOVY-12314
     * (package-private, protected) that leniency no longer admits plain property
     * syntax to a field of a foreign nest that Java rules would reject — a
     * direct field access that static compilation cannot honour (no access
     * bridge exists). The deliberate dynamic escape hatches remain: attribute
     * access (.@), except to a private field of a superclass through a receiver
     * whose type is a subclass (JLS 8.2), which dynamic Groovy rejects too, and
     * closure bodies (GROOVY-9195) — including delegate-resolved access — whose
     * property dispatch stays dynamic-capable under static compilation.
     */
    private boolean isFieldAccessible(final FieldNode field, final ClassNode receiver, final PropertyExpression expression, final String delegationData, final boolean lhsOfAssignment) {
        // GROOVY-12310: when the qualifying type itself is out of reach (e.g. a public
        // enum constant of a package-private nested enum), no static emission can name
        // it -- the JVM rejects the class resolution before it looks at the member
        if (!hasAccessToClass(typeCheckingContext.getEnclosingClassNode(), receiver)) {
            return false;
        }
        boolean superField = isSuperExpression(expression.getObjectExpression());
        // GROOVY-12513: statically compiled code of the field's nest reads the field of a variable's declared type directly
        boolean declaredTypeField = field.getDeclaringClass().equals(getDeclaredReceiverType(expression.getObjectExpression()))
                && inSameNest(field.getDeclaringClass(), typeCheckingContext.getEnclosingClassNode());
        // JLS 8.2: a private instance field is not a member of a subclass, and the meta-class
        // of a subclass offers no private field of its superclass, so "sub.@name" fails at run
        // time; "this.@name" and "super.@name" use the field directly, as in dynamic Groovy
        if (expression instanceof AttributeExpression && !field.isStatic() && !superField
                && !isThisExpression(expression.getObjectExpression())
                && !field.getDeclaringClass().equals(receiver)
                && !declaredTypeField
                && isInheritedPrivateMember(field.getModifiers(), field.getDeclaringClass())
                // GROOVY-12610: dynamic dispatch reaches the field from a subclass in the nest of its class,
                // also from an inner one, since an attribute is never one of an enclosing instance
                && !(typeCheckingContext.getEnclosingClassNode().isDerivedFrom(field.getDeclaringClass())
                    && inSameNest(field.getDeclaringClass(), typeCheckingContext.getEnclosingClassNode())
                    && receiver.isDerivedFrom(typeCheckingContext.getEnclosingClassNode()))) {
            return false;
        }
        boolean exactReceiver = (!superField && !field.getDeclaringClass().isAbstract() // GROOVY-7300, GROOVY-11358
                && (receiver.equals(field.getDeclaringClass()) || declaredTypeField));
        if (exactReceiver && delegationData == null
                && typeCheckingContext.getEnclosingClosure() == null
                && !(expression instanceof AttributeExpression)
                && !hasAccessToMember(typeCheckingContext.getEnclosingClassNode(), field.getDeclaringClass(), field.getModifiers()) // GROOVY-12314
                && !inSameNest(field.getDeclaringClass(), typeCheckingContext.getEnclosingClassNode())) {
            exactReceiver = false; // GROOVY-12290
        }
        // GROOVY-12610: a private field is not inherited, so it is not a member of a subclass receiver where dynamic
        // dispatch does not find it either. Statically compiled code still reads the field of a variable's declared
        // type, of a delegate and through its own chain of enclosing instances: for it only a receiver that is
        // written out and is not of the calling class is rejected
        boolean staticDispatch = isStaticDispatchScope();
        if ((superField || !receiver.equals(field.getDeclaringClass())) && !(expression instanceof AttributeExpression)
                && !(staticDispatch && (declaredTypeField || delegationData != null))
                && isDynamicallyUnreachableThroughSubclass(field, receiver, expression, lhsOfAssignment, staticDispatch)) {
            return false;
        }
        return exactReceiver
                || hasAccessToMember(typeCheckingContext.getEnclosingClassNode(), field.getDeclaringClass(), field.getModifiers());
    }

    /**
     * Determines if dynamic dispatch cannot find the field when it is accessed
     * through a subclass of its declaring class from the current position. The
     * metaclass of a subclass does not list a private instance field of a
     * superclass. Code of the declaring class reaches it, and so does code of
     * a subclass in the nest of the declaring class, for a receiver of the
     * calling class or through {@code super}. An inner class whose chain of
     * enclosing instances leads to the declaring class reaches the field of
     * the enclosing instance instead: the runtime falls back to that instance
     * only for a receiver of the calling class, and not for a write through
     * {@code super}. Static compilation accesses the field directly from any
     * class of its nest.
     */
    private boolean isDynamicallyUnreachableThroughSubclass(final FieldNode field, final ClassNode receiver, final PropertyExpression expression, final boolean lhsOfAssignment, final boolean otherReceiverOnly) {
        if (!field.isPrivate() || field.isStatic()) return false;
        ClassNode declaringClass = field.getDeclaringClass();
        ClassNode enclosingClass = typeCheckingContext.getEnclosingClassNode();
        if (enclosingClass.equals(declaringClass)) return false;
        Expression objectExpression = expression.getObjectExpression();
        boolean superField = isSuperExpression(objectExpression);
        if (!superField && !receiver.isDerivedFrom(enclosingClass) && objectExpression.getNodeMetaData("implicit outer this") == null) {
            return true;
        }
        if (otherReceiverOnly) return false;
        for (ClassNode cn = enclosingClass; !cn.equals(declaringClass); cn = cn.getOuterClass()) {
            if (cn.getOuterClass() == null || hasNoEnclosingInstance(cn)) {
                // no enclosing instance of the declaring class: a subclass in its nest reaches the field itself
                return !(enclosingClass.isDerivedFrom(declaringClass) && inSameNest(declaringClass, enclosingClass));
            }
        }
        // the enclosing instance stands in, except through super, which names the field of this instance
        return superField && !(enclosingClass.isDerivedFrom(declaringClass) && inSameNest(declaringClass, enclosingClass));
    }

    /**
     * Determines if dynamic dispatch reaches a private instance member of
     * {@code declaringClass} on a receiver of the given type from the class
     * being checked: that class is a subclass of the declaring class and in
     * its nest, the receiver is an instance of it (or its superclass, for
     * {@code this} or {@code super}), and no chain of enclosing instances leads
     * from it to the declaring class, which the runtime would use instead.
     */
    private boolean isReachableThroughNestedSubclass(final ClassNode declaringClass, final ClassNode receiver, final boolean thisOrSuper) {
        return isReachableThroughSubclassInNest(typeCheckingContext.getEnclosingClassNode(), declaringClass, receiver, thisOrSuper);
    }

    private boolean storeField(final FieldNode field, final PropertyExpression expression, final Receiver<String> receiver, final ClassCodeVisitorSupport visitor, final boolean lhsOfAssignment) {
        boolean accessible = isFieldAccessible(field, receiver.getType(), expression, receiver.getData(), lhsOfAssignment);
        if (!accessible) {
            if (expression instanceof AttributeExpression) {
                addStaticTypeError("Cannot access field: " + field.getName() + " of class: " + prettyPrintTypeName(field.getDeclaringClass()), expression.getProperty());
            } else {
                // GROOVY-12314: fall through to accessor, extension or map/list resolution
                // remember a rejected package-private or protected field declared by the
                // receiver's own class: if nothing else resolves the property, the error
                // reports the access violation rather than a missing property. A private
                // field stays hidden (GROOVY-12290), and an inaccessible inherited field is
                // not a member of the subclass (JLS 8.2; GROOVY-9093, GROOVY-9293).
                if (!field.isPrivate() && receiver.getType().equals(field.getDeclaringClass())) {
                    expression.putNodeMetaData("inaccessible field", field);
                }
                return false;
            }
        }

        if (visitor != null) visitor.visitField(field);
        checkOrMarkPrivateAccess(expression, field, lhsOfAssignment);
        storeReceiverData(expression, receiver); // sets IMPLICIT_RECIEVER and PROPERTY_OWNER
        ClassNode fieldType = field.getOriginType();
        if (!lhsOfAssignment) {
            ClassNode flowType = finalFieldFlowType(field);
            if (flowType != null) fieldType = flowType;
        }
        storeWithResolve(fieldType, receiver.getType(), field.getDeclaringClass(), field.isStatic(), expression);
        if (lhsOfAssignment || typeCheckingContext.isTargetOfEnclosingAssignment(expression)) {
            recordWildcardMemberWriteTarget(fieldType, receiver.getType(), field.getDeclaringClass(), field.isStatic(), expression);
        }
        if (field.isFinal()) {
            MethodNode enclosing = typeCheckingContext.getEnclosingMethod();
            if (enclosing == null || !enclosing.getName().endsWith("init>"))
                expression.putNodeMetaData(READONLY_PROPERTY, Boolean.TRUE); // GROOVY-5450
        } else if (accessible) {
            expression.removeNodeMetaData(READONLY_PROPERTY); // GROOVY-9127
        }
        return true;
    }

    private boolean storeProperty(final PropertyNode property, final PropertyExpression expression, final Receiver<String> receiver, final ClassCodeVisitorSupport visitor, final boolean lhsOfAssignment) {
        if (visitor != null) visitor.visitProperty(property);

        ClassNode propertyType = property.getOriginType();
        storeWithResolve(propertyType, receiver.getType(), property.getDeclaringClass(), property.isStatic(), expression);
        if (lhsOfAssignment) {
            recordWildcardMemberWriteTarget(propertyType, receiver.getType(), property.getDeclaringClass(), property.isStatic(), expression);
        }

        storeReceiverData(expression, receiver);

        if (property.isFinal()) {
            expression.putNodeMetaData(READONLY_PROPERTY, Boolean.TRUE);
        } else {
            expression.removeNodeMetaData(READONLY_PROPERTY);
        }

        String methodName;
        ClassNode returnType;
        Parameter[] parameters;
        if (!lhsOfAssignment) {
            methodName = property.getGetterNameOrDefault();
            returnType = propertyType;
            parameters = Parameter.EMPTY_ARRAY;
        } else {
            methodName = property.getSetterNameOrDefault();
            returnType = VOID_TYPE;
            parameters = new Parameter[]{new Parameter(propertyType, "value")};
        }
        MethodNode accessMethod = new MethodNode(methodName, Opcodes.ACC_PUBLIC | (property.isStatic() ? Opcodes.ACC_STATIC : 0), returnType, parameters, ClassNode.EMPTY_ARRAY, null);
        accessMethod.setDeclaringClass(property.getDeclaringClass());
        accessMethod.setSynthetic(true);

        expression.putNodeMetaData(DIRECT_METHOD_CALL_TARGET, accessMethod); // GROOVY-11029
        if (!property.isStatic()) {
            checkSuperCallFromClosure(expression, accessMethod);
            if (lhsOfAssignment && isCompoundAssignment(typeCheckingContext.getEnclosingBinaryExpression())) {
                // "super.name += value" or "super.name++" reads the property, too
                MethodNode getter = new MethodNode(property.getGetterNameOrDefault(), Opcodes.ACC_PUBLIC, propertyType, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, null);
                getter.setDeclaringClass(property.getDeclaringClass());
                getter.setSynthetic(true);
                checkSuperCallFromClosure(expression, getter);
            }
        }
        extension.onMethodSelection(expression, accessMethod);
        return true;
    }

    private void storeWithResolve(ClassNode type, final ClassNode receiver, final ClassNode declaringClass, final boolean isStatic, final Expression expressionToStoreOn) {
        if (!isStatic && !type.isGenericsPlaceHolder() && !type.isArray()
                && isRawType(receiver) && mentionsTypeParameterWithRawBound(type, receiver)) {
            type = type.getPlainNodeReference(); // JLS 4.8: the erasure, not a raw bound
        } else if (!isStatic && GenericsUtils.hasUnresolvedGenerics(type)) {
            type = resolveGenericsWithContext(extractPlaceHolders(receiver, declaringClass), type);
        }
        if (expressionToStoreOn instanceof PropertyExpression) {
            storeInferredTypeForPropertyExpression((PropertyExpression) expressionToStoreOn, type);
        } else {
            storeType(expressionToStoreOn, type);
        }
    }

    private static void recordWildcardMapWriteTarget(final ClassNode receiverType, final PropertyExpression pexp) {
        pexp.removeNodeMetaData(WILDCARD_WRITE_TARGET);
        pexp.removeNodeMetaData(WILDCARD_WRITE_KEY);
        if (!isOrImplements(receiverType, MAP_TYPE)) return;
        Map<GenericsTypeName, GenericsType> placeholders = extractPlaceHolders(receiverType, MAP_TYPE);
        GenericsType[] mapParams = MAP_TYPE.getGenericsTypes();
        if (mapParams != null && mapParams.length == 2) {
            GenericsType keyType = placeholders.get(new GenericsTypeName(mapParams[0].getName()));
            GenericsType valType = placeholders.get(new GenericsTypeName(mapParams[1].getName()));
            if (isSharedVariableWildcard(keyType)) pexp.putNodeMetaData(WILDCARD_WRITE_KEY, keyType);
            if (isSharedVariableWildcard(valType)) pexp.putNodeMetaData(WILDCARD_WRITE_TARGET, valType);
        }
    }

    private static boolean isSharedVariableWildcard(final GenericsType gt) {
        return gt != null && gt.isWildcard() && Boolean.TRUE.equals(gt.getType().getNodeMetaData(SHARED_VARIABLE_WILDCARD));
    }

    private void recordWildcardMemberWriteTarget(final ClassNode memberType, final ClassNode receiver, final ClassNode declaringClass, final boolean isStatic, final Expression target) {
        target.removeNodeMetaData(WILDCARD_WRITE_TARGET);
        target.removeNodeMetaData(WILDCARD_WRITE_KEY);
        if (isStatic || !GenericsUtils.hasUnresolvedGenerics(memberType)) return;
        Map<GenericsTypeName, GenericsType> placeholders = extractPlaceHolders(receiver, declaringClass);
        Set<ClassNode> seenOuters = null;
        for (ClassNode outer = receiver.getOuterClassType(); outer != null; outer = outer.getOuterClassType()) {
            if (seenOuters == null) seenOuters = Collections.newSetFromMap(new IdentityHashMap<>());
            if (!seenOuters.add(outer)) break;
            extractPlaceHolders(outer, outer.redirect()).forEach(placeholders::putIfAbsent);
        }
        if (placeholders.isEmpty()) return;
        if (memberType.isGenericsPlaceHolder()) {
            GenericsType witness = placeholders.get(new GenericsTypeName(memberType.getUnresolvedName()));
            if (witness != null && witness.isWildcard()) {
                target.putNodeMetaData(WILDCARD_WRITE_TARGET, witness);
            }
            return;
        }
        Set<String> used = new HashSet<>();
        collectTypeVariableNames(memberType, used);
        Map<GenericsTypeName, GenericsType> captured = null;
        for (String name : used) {
            GenericsTypeName key = new GenericsTypeName(name);
            GenericsType witness = placeholders.get(key);
            if (witness != null && witness.isWildcard()) {
                if (captured == null) captured = new HashMap<>(placeholders);
                ClassNode bound = getCombinedBoundType(witness);
                ClassNode capture = new ClassNode(prettyPrintCapture(witness), 0, bound.isInterface() ? OBJECT_TYPE : bound);
                if (bound.isInterface()) capture.setInterfaces(new ClassNode[]{bound});
                captured.put(key, new GenericsType(capture));
            }
        }
        if (captured != null) {
            ClassNode resolved = resolveCovariantLowerBounds(memberType, fullyResolveType(memberType, captured), placeholders);
            target.putNodeMetaData(WILDCARD_WRITE_TARGET, resolved);
        }
    }

    private static ClassNode resolveCovariantLowerBounds(final ClassNode original, final ClassNode resolved, final Map<GenericsTypeName, GenericsType> placeholders) {
        GenericsType[] originalArgs = original.getGenericsTypes();
        GenericsType[] resolvedArgs = resolved.getGenericsTypes();
        if (originalArgs == null || resolvedArgs == null || originalArgs.length != resolvedArgs.length) return resolved;
        GenericsType[] adjusted = null;
        for (int i = 0; i < originalArgs.length; i += 1) {
            GenericsType orig = originalArgs[i];
            if (orig.isWildcard() && orig.getLowerBound() == null
                    && orig.getUpperBounds() != null && orig.getUpperBounds().length == 1) {
                ClassNode origBound = orig.getUpperBounds()[0];
                if (origBound.isGenericsPlaceHolder()) {
                    GenericsType witness = placeholders.get(new GenericsTypeName(origBound.getUnresolvedName()));
                    if (witness != null && witness.isWildcard() && witness.getLowerBound() != null) {
                        if (adjusted == null) adjusted = resolvedArgs.clone();
                        adjusted[i] = GenericsUtils.buildWildcardType(witness.getLowerBound());
                    }
                } else if (resolvedArgs[i].isWildcard() && resolvedArgs[i].getUpperBounds() != null && resolvedArgs[i].getUpperBounds().length == 1) {
                    ClassNode resolvedBound = resolvedArgs[i].getUpperBounds()[0];
                    ClassNode nextBound = resolveCovariantLowerBounds(origBound, resolvedBound, placeholders);
                    if (nextBound != resolvedBound) {
                        if (adjusted == null) adjusted = resolvedArgs.clone();
                        adjusted[i] = GenericsUtils.buildWildcardType(nextBound);
                    }
                }
            }
        }
        if (adjusted == null) return resolved;
        ClassNode copy = resolved.getPlainNodeReference();
        copy.setGenericsTypes(adjusted);
        return copy;
    }

    private boolean checkWildcardWriteTarget(final BinaryExpression assignmentExpression, final Expression leftExpression, final Expression rightExpression, final ClassNode rType) {
        GenericsType keyWildcard = leftExpression.getNodeMetaData(WILDCARD_WRITE_KEY);
        if (keyWildcard != null) {
            ClassNode lower = keyWildcard.getLowerBound();
            if (lower == null || !isSubtypeForLowerBound(STRING_TYPE, wrapTypeIfNecessary(lower))) {
                addStaticTypeError("Cannot assign value of type java.lang.String to variable of type " + prettyPrintCapture(keyWildcard), assignmentExpression);
                return true;
            }
        }
        Object target = leftExpression.getNodeMetaData(WILDCARD_WRITE_TARGET);
        if (target == null || isNullConstant(rightExpression) || rType == UNKNOWN_PARAMETER_TYPE) {
            return false;
        }
        if (target instanceof GenericsType wildcard) {
            ClassNode lower = wildcard.getLowerBound();
            if (lower != null && isSubtypeForLowerBound(wrapTypeIfNecessary(rType), wrapTypeIfNecessary(lower))) {
                return false;
            }
            addStaticTypeError("Cannot assign value of type " + prettyPrintType(rType) + " to variable of type " + prettyPrintCapture(wildcard), rightExpression);
            return true;
        }
        if (target instanceof ClassNode capturedType) {
            ClassNode wrapped = wrapTypeIfNecessary(rType);
            boolean compatible = GenericsUtils.buildWildcardType(capturedType).isCompatibleWith(wrapped)
                    && !hasIncompatibleGenerics(capturedType, wrapped);
            if (compatible && hasConcreteTypeArguments(capturedType)) {
                ClassNode viewed = wrapped.equals(capturedType) ? wrapped : GenericsUtils.parameterizeType(wrapped, capturedType);
                compatible = hasConcreteTypeArguments(viewed);
            }
            if (compatible) return false;
            addStaticTypeError("Cannot assign value of type " + prettyPrintType(rType) + " to variable of type " + prettyPrintType(capturedType), rightExpression);
            return true;
        }
        return false;
    }

    private ClassNode resolveGenericsWithContext(final Map<GenericsTypeName, GenericsType> resolvedPlaceholders, final ClassNode currentType) {
        Map<GenericsTypeName, GenericsType> placeholdersFromContext = extractGenericsParameterMapOfThis(typeCheckingContext);
        return resolveClassNodeGenerics(resolvedPlaceholders, placeholdersFromContext, currentType);
    }

    private void storeInferredTypeForPropertyExpression(final PropertyExpression pexp, final ClassNode type) {
        if (pexp.isSpreadSafe()) {
            storeType(pexp, extension.buildListType(type));
        } else {
            storeType(pexp, type);
        }
    }

    /**
     * Updates expression if delegation metadata is present for delegate, owner,
     * or any other implicit-receiver scenario.
     *
     * @param exp a method call or property access expression
     * @param receiver the receiver type and delegation metadata
     */
    private void storeReceiverData(final Expression exp, final Receiver<?> receiver) {
        var delegationData = receiver.getData();
        if (delegationData != null) {
            exp.putNodeMetaData(IMPLICIT_RECEIVER, delegationData);
            Expression objectExpression = getObjectExpression(exp);
            if (objectExpression != null && receiver.getType().redirect().getGenericsTypes() != null) {
                // when the receiver class is parameterized, the declaring class of a field, method or property
                // is not enough to propagate type arguments to the static compiler -- so save type information
                objectExpression.putNodeMetaData(StaticCompilationMetadataKeys.PROPERTY_OWNER, receiver.getType());
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitProperty(final PropertyNode node) {
        boolean osc = typeCheckingContext.isInStaticContext;
        typeCheckingContext.pushTemporaryTypeInfo(); // GROOVY-12166: member scope
        try {
            typeCheckingContext.isInStaticContext = node.isInStaticContext();
            currentProperty = node;
            SharedVariableExpressionRewriter.rewrite(node);
            visitAnnotations(node);
            visitClassCodeContainer(node.getGetterBlock());
            visitClassCodeContainer(node.getSetterBlock());
        } finally {
            currentProperty = null;
            typeCheckingContext.popTemporaryTypeInfo();
            typeCheckingContext.isInStaticContext = osc;
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitField(final FieldNode node) {
        pullStaticInitializer(node.getDeclaringClass()); // static blocks run before field initializers can be observed
        boolean osc = typeCheckingContext.isInStaticContext;
        typeCheckingContext.pushTemporaryTypeInfo(); // GROOVY-12166: member scope
        try {
            typeCheckingContext.isInStaticContext = node.isInStaticContext();
            currentField = node;
            SharedVariableExpressionRewriter.rewrite(node);
            visitAnnotations(node);
            checkWithSharedVariableTypes(null, node.getInitialExpression(), () -> visitInitialExpression(node.getInitialExpression(), new FieldExpression(node), node));
        } finally {
            currentField = null;
            typeCheckingContext.popTemporaryTypeInfo();
            typeCheckingContext.isInStaticContext = osc;
        }
    }

    private void visitInitialExpression(final Expression value, final Expression target, final ASTNode origin) {
        if (value != null) {
            ClassNode lType = target.getType();
            applyTargetType(lType, value); // GROOVY-9977

            typeCheckingContext.pushEnclosingBinaryExpression(assignX(target, value, origin));

            value.visit(this);
            ClassNode rType = getType(value);
            if (value instanceof ConstructorCallExpression) {
                inferDiamondType((ConstructorCallExpression) value, lType);
            }

            BinaryExpression dummy = typeCheckingContext.popEnclosingBinaryExpression();
            ClassNode resultType = getResultType(lType, ASSIGN, rType, dummy);
            typeCheckAssignment(dummy, target, lType, value, resultType);
            if (target instanceof FieldExpression fieldExpression) {
                recordFinalFieldFlowType(fieldExpression.getField(), resultType);
            }
        }
    }

    /**
     * Visits the static blocks and the instance initializer blocks of a class
     * before its first constructor body or method, because they run before
     * either and may assign a final field.
     */
    private void prepareFinalFieldFlow(final ClassNode cn) {
        if (cn == null || !cn.isPrimaryClassNode()) return;
        pullStaticInitializer(cn);
        visitObjectInitializerStatements(cn);
    }

    private void pullStaticInitializer(final ClassNode cn) {
        if (cn == null) return;
        ClassNode owner = cn.redirect();
        if (!owner.isPrimaryClassNode()) return;
        if (Boolean.TRUE.equals(owner.putNodeMetaData(STATIC_INIT_PULLED, Boolean.TRUE))) return;
        MethodNode clinit = owner.getDeclaredMethod("<clinit>", Parameter.EMPTY_ARRAY);
        if (clinit != null && !shouldSkipMethodNode(clinit)) {
            visitMethod(clinit);
        }
    }

    private void recordFinalFieldAssignment(final Expression lhs, final ClassNode type) {
        if (inFinalFieldInitializerContext()) {
            recordFinalFieldFlowType(assignedFinalDynamicField(lhs), type);
        }
    }

    /**
     * Combines the type of a value assigned to a final field with the types
     * assigned before. A {@code null} value says nothing about the type. A
     * value of no one type, such as {@code Object} or a bound synthesized by
     * {@link WideningCategories#lowestUpperBound}, blocks the flow type: a
     * bound of several types invites overload ambiguity that is hard to
     * trace back to the constructors that produced it.
     */
    private void recordFinalFieldFlowType(final FieldNode field, final ClassNode type) {
        if (!isFinalDynamicField(field)) return;
        Object previous = field.getNodeMetaData(FINAL_FIELD_FLOW_TYPE);
        if (previous == FLOW_TYPE_BLOCKED) return;
        if (type == null || type == UNKNOWN_PARAMETER_TYPE || isPrimitiveVoid(type)) return;
        ClassNode next = previous instanceof ClassNode existing ? lowestUpperBound(existing, type) : type;
        field.putNodeMetaData(FINAL_FIELD_FLOW_TYPE, isFlowType(next) ? next : FLOW_TYPE_BLOCKED);
    }

    /**
     * Blocks the flow type of a final field written other than by a plain
     * assignment: by a compound assignment, by {@code ++} or {@code --}, or
     * as an element of a tuple. Static compilation writes such an operation
     * with the declared type of the field.
     */
    private void blockFinalFieldFlow(final Expression lhs) {
        if (!inFinalFieldInitializerContext()) return;
        if (lhs instanceof TupleExpression tuple) {
            for (Expression element : tuple.getExpressions()) {
                blockFinalFieldFlow(element);
            }
            return;
        }
        FieldNode field = assignedFinalDynamicField(lhs);
        if (field != null) field.putNodeMetaData(FINAL_FIELD_FLOW_TYPE, FLOW_TYPE_BLOCKED);
    }

    /** A field initializer, an initializer block or a constructor: where a final field may be assigned. */
    private boolean inFinalFieldInitializerContext() {
        MethodNode method = typeCheckingContext.getEnclosingMethod();
        if (method == null) return currentField != null;
        return method.isConstructor() || method.isStaticConstructor();
    }

    private FieldNode assignedFinalDynamicField(final Expression lhs) {
        FieldNode field = null;
        if (lhs instanceof VariableExpression ve) {
            Variable variable = ve.getAccessedVariable();
            if (variable instanceof FieldNode fn) field = fn;
            else if (variable instanceof PropertyNode pn) field = pn.getField();
        } else if (lhs instanceof FieldExpression fe) {
            field = fe.getField();
        } else if (lhs instanceof PropertyExpression pe) {
            String name = pe.getPropertyAsString();
            Expression object = pe.getObjectExpression();
            ClassNode owner = null;
            if (object instanceof ClassExpression ce) {
                owner = ce.getType();
            } else if (isThisExpression(object) || isSuperExpression(object)) {
                owner = typeCheckingContext.getEnclosingClassNode();
            }
            if (name != null && owner != null) field = owner.getField(name);
        }
        return isFinalDynamicField(field) ? field : null;
    }

    private ClassNode finalFieldFlowType(final FieldNode field) {
        if (!isFinalDynamicField(field) || !isDirectFieldRead(field)) return null;
        Object flow = field.getNodeMetaData(FINAL_FIELD_FLOW_TYPE);
        return flow instanceof ClassNode type ? type : null;
    }

    /**
     * Tells whether a read gets the value of the field: the read is in the
     * declaring class and, for an instance property, not in a closure or
     * lambda, which reads the property through its getter. The getter may be
     * overridden by a subclass, unless the class is final and the getter is
     * generated.
     */
    private boolean isDirectFieldRead(final FieldNode field) {
        ClassNode owner = field.getDeclaringClass();
        ClassNode enclosing = typeCheckingContext.getEnclosingClassNode();
        if (owner == null || enclosing == null || enclosing.redirect() != owner.redirect()) return false;
        if (typeCheckingContext.getEnclosingClosure() == null || field.isStatic()) return true;
        if (owner.getProperty(field.getName()) == null) return true;
        return Modifier.isFinal(owner.getModifiers()) && owner.getGetterMethod("get" + capitalize(field.getName()), false) == null;
    }

    private static boolean isFinalDynamicField(final FieldNode field) {
        return field != null && field.isFinal() && isDynamicTyped(field.getOriginType());
    }

    /** One class or interface; not {@code Object}, and not a bound synthesized from several types. */
    private static boolean isFlowType(final ClassNode type) {
        return !isDynamicTyped(type) && !isObjectType(type)
                && !(type instanceof WideningCategories.LowestUpperBoundClassNode)
                && !(type instanceof UnionTypeClassNode)
                && !(type instanceof IntersectionTypeClassNode);
    }

    /** {@inheritDoc} */
    @Override
    public void visitForLoop(final ForStatement forLoop) {
        // collect every variable expression used in the loop body
        Map<VariableExpression, ClassNode> varTypes = new HashMap<>();
        forLoop.getLoopBlock().visit(new VariableExpressionTypeMemoizer(varTypes));

        // visit body
        Map<VariableExpression, List<ClassNode>> oldTracker = pushAssignmentTracking();
        Expression collectionExpression = forLoop.getCollectionExpression();
        if (collectionExpression instanceof ClosureListExpression closureList) {
            // for (int i=0; i<...; i++) style loop
            if (closureList.getExpressions().size() > 1) addInstanceOfGuards(closureList.getExpression(1)); // the condition
            typeCheckingContext.pushTemporaryTypeInfo(); // the condition narrows in the loop only
            super.visitForLoop(forLoop);
            popTemporaryTypeInfoKeepingAssignments();
        } else {
            visitStatement(forLoop);
            collectionExpression.visit(this);
            ClassNode collectionType = getType(collectionExpression);
            ClassNode forLoopVariableType = forLoop.getValueVariable().getType();
            ClassNode componentType;
            if (isStringType(collectionType)) {
                if (isWrapperCharacter(getWrapper(forLoopVariableType))) {
                    // we support auto-coercion for char
                    componentType = forLoopVariableType;
                } else {
                    componentType = STRING_TYPE;
                }
            } else if (isClassType(collectionType) && collectionType.getGenericsTypes() != null
                  && collectionType.getGenericsTypes()[0].getType().isDerivedFrom(Enum_Type)) {
                componentType = collectionType.getGenericsTypes()[0].getType(); // GROOVY-11597
            } else {
                componentType = inferComponentType(collectionType, null);
                if (componentType == null) {
                    componentType = OBJECT_TYPE;
                } else if (getUnwrapper(componentType).equals(forLoopVariableType)) {
                    componentType = forLoopVariableType; // prefer the primitive type
                }
            }
            if (!checkCompatibleAssignmentTypes(forLoopVariableType, componentType)) {
                addStaticTypeError("Cannot loop with element of type " + prettyPrintType(forLoopVariableType) + " with collection of type " + prettyPrintType(collectionType), forLoop);
            }
            if (!isDynamicTyped(forLoopVariableType)) { // user-supplied type
                componentType = forLoopVariableType;
            }
            typeCheckingContext.controlStructureVariables.put(forLoop.getValueVariable(), componentType);
            try {
                forLoop.getLoopBlock().visit(this);
            } finally {
                typeCheckingContext.controlStructureVariables.remove(forLoop.getValueVariable());
            }
        }
        if (isSecondPassNeededForControlStructure(varTypes, oldTracker)) {
            visitForLoop(forLoop);
        }
    }

    /**
     * Returns the inferred loop element type given a loop collection type. Used,
     * for example, to infer the element type of a {@code for (e in list)} loop.
     *
     * @param collectionType the type of the collection
     * @return the inferred component type
     * @see #inferComponentType
     */
    public static ClassNode inferLoopElementType(final ClassNode collectionType) {
        ClassNode componentType;
        if (collectionType.isArray()) { // GROOVY-11335
            componentType = collectionType.getComponentType();

        } else if (isOrImplements(collectionType, ITERABLE_TYPE)) {
            ClassNode col = GenericsUtils.parameterizeType(collectionType, ITERABLE_TYPE);
            componentType = getCombinedBoundType(col.getGenericsTypes()[0]);

        } else if (isOrImplements(collectionType, MAP_TYPE)) { // GROOVY-6240
            ClassNode col = GenericsUtils.parameterizeType(collectionType, MAP_TYPE);
            componentType = GenericsUtils.makeClassSafe0(MAP_ENTRY_TYPE, col.getGenericsTypes());

        } else if (isOrImplements(collectionType, STREAM_TYPE)) { // GROOVY-10476
            ClassNode col = GenericsUtils.parameterizeType(collectionType, STREAM_TYPE);
            componentType = getCombinedBoundType(col.getGenericsTypes()[0]);

        } else if (isOrImplements(collectionType, Iterator_TYPE)) { // GROOVY-10712
            ClassNode col = GenericsUtils.parameterizeType(collectionType, Iterator_TYPE);
            componentType = getCombinedBoundType(col.getGenericsTypes()[0]);

        } else if (isOrImplements(collectionType, ENUMERATION_TYPE)) { // GROOVY-6123
            ClassNode col = GenericsUtils.parameterizeType(collectionType, ENUMERATION_TYPE);
            componentType = getCombinedBoundType(col.getGenericsTypes()[0]);

        } else if (isStringType(collectionType)) {
            componentType = STRING_TYPE;
        } else {
            componentType = OBJECT_TYPE;
        }
        return componentType;
    }

    /**
     * Returns {@code Iterable<E>} for the call a {@code for await} loop makes to
     * convert its source, {@code AsyncSupport.toIterable(source)}, where {@code E}
     * is the element type of a non-primitive array, {@code Iterable}, {@code Iterator} or
     * {@code Flow.Publisher} source. The method declares {@code <T> Iterable<T>}
     * and takes an {@code Object}, so nothing else gives {@code T} a type.
     *
     * @return the type, or {@code null} for another method or kind of source
     */
    private static ClassNode forAwaitIterableType(final MethodNode method, final ClassNode[] argumentTypes) {
        if (argumentTypes.length != 1 || !"toIterable".equals(method.getName())
                || !ASYNC_SUPPORT_TYPE.equals(method.getDeclaringClass())) {
            return null;
        }
        ClassNode sourceType = argumentTypes[0];
        ClassNode elementType;
        if (sourceType.isArray()) {
            elementType = sourceType.getComponentType();
            if (isPrimitiveType(elementType)) return null; // not a source the conversion accepts
        } else if (isOrImplements(sourceType, ITERABLE_TYPE) || isOrImplements(sourceType, Iterator_TYPE)) {
            elementType = inferLoopElementType(sourceType);
        } else if (isOrImplements(sourceType, FLOW_PUBLISHER_TYPE)) {
            ClassNode publisher = GenericsUtils.parameterizeType(sourceType, FLOW_PUBLISHER_TYPE);
            elementType = getCombinedBoundType(publisher.getGenericsTypes()[0]);
        } else {
            return null;
        }
        return GenericsUtils.makeClassSafe0(ITERABLE_TYPE, wrapTypeIfNecessary(elementType).asGenericsType());
    }

    /**
     * Indicates whether a second pass is needed after visiting a control structure.
     */
    protected boolean isSecondPassNeededForControlStructure(final Map<VariableExpression, ClassNode> startTypes, final Map<VariableExpression, List<ClassNode>> oldTracker) {
        for (Map.Entry<VariableExpression, ClassNode> entry : popAssignmentTracking(oldTracker).entrySet()) {
            Variable key = findTargetVariable(entry.getKey());
            if (startTypes.containsKey(key)
                    && !startTypes.get(key).equals(entry.getValue())) {
                return true;
            }
        }
        return false;
    }

    /** {@inheritDoc} */
    @Override
    public void visitWhileLoop(final WhileStatement loop) {
        Map<VariableExpression, ClassNode> startTypes = new HashMap<>();
        loop.getLoopBlock().visit(new VariableExpressionTypeMemoizer(startTypes));
        Map<VariableExpression, List<ClassNode>> oldTracker = pushAssignmentTracking();

        typeCheckingContext.pushTemporaryTypeInfo(); // the condition narrows in the loop only
        super.visitWhileLoop(loop);
        popTemporaryTypeInfoKeepingAssignments();

        if (isSecondPassNeededForControlStructure(startTypes, oldTracker)) { // GROOVY-11474
            visitWhileLoop(loop);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitBitwiseNegationExpression(final BitwiseNegationExpression expression) {
        super.visitBitwiseNegationExpression(expression);
        ClassNode type = getType(expression);
        ClassNode typeRe = type.redirect();
        ClassNode resultType;
        if (isBigIntCategory(typeRe)) {
            // allow any internal number that is not a floating point one
            resultType = type;
        } else if (isStringType(typeRe) || isGStringType(typeRe)) {
            resultType = PATTERN_TYPE;
        } else if (typeRe.equals(ArrayList_TYPE)) {
            resultType = ArrayList_TYPE;
        } else if (typeRe.equals(PATTERN_TYPE)) {
            resultType = PATTERN_TYPE;
        } else {
            MethodNode mn = findMethodOrFail(expression, type, "bitwiseNegate");
            if (mn != null) {
                resultType = mn.getReturnType();
            } else {
                resultType = OBJECT_TYPE;
            }
        }
        storeType(expression, resultType);
    }

    /** {@inheritDoc} */
    @Override
    public void visitUnaryPlusExpression(final UnaryPlusExpression expression) {
        super.visitUnaryPlusExpression(expression);
        negativeOrPositiveUnary(expression, "positive");
    }

    /** {@inheritDoc} */
    @Override
    public void visitUnaryMinusExpression(final UnaryMinusExpression expression) {
        super.visitUnaryMinusExpression(expression);
        negativeOrPositiveUnary(expression, "negative");
    }

    /** {@inheritDoc} */
    @Override
    public void visitPostfixExpression(final PostfixExpression expression) {
        Expression operand = expression.getExpression();
        int operator = expression.getOperation().getType();
        visitPrefixOrPostixExpression(expression, operand, operator);
    }

    /** {@inheritDoc} */
    @Override
    public void visitPrefixExpression(final PrefixExpression expression) {
        Expression operand = expression.getExpression();
        int operator = expression.getOperation().getType();
        visitPrefixOrPostixExpression(expression, operand, operator);
    }

    private void visitPrefixOrPostixExpression(final Expression origin, final Expression operand, final int operator) {
        Optional<Token> token = TokenUtil.asAssignment(operator);
        // push "operand += 1" or "operand -= 1" onto stack for LHS checks
        token.ifPresent(value -> typeCheckingContext.pushEnclosingBinaryExpression(binX(operand, value, constX(1))));
        try {
            blockFinalFieldFlow(operand);
            operand.visit(this);
            SetterInfo setterInfo = removeSetterInfo(operand);
            if (setterInfo != null) {
                BinaryExpression rewrite = typeCheckingContext.getEnclosingBinaryExpression();
                rewrite.setSourcePosition(origin);
                if (ensureValidSetter(rewrite, operand, rewrite.getRightExpression(), setterInfo)) {
                    return;
                }
            } else if (operand instanceof PropertyExpression pexp && operand.getNodeMetaData(READONLY_PROPERTY) != null) {
                // GROOVY-12594: "x++" also reads x; as for "x op= y", if the read resolves dynamically, so does x
                PropertyExpression read = propX(pexp.getObjectExpression(), pexp.getProperty(), pexp.isSafe());
                read.setImplicitThis(pexp.isImplicitThis());
                read.setSourcePosition(pexp);
                read.visit(this);
                rememberDynamicRead(operand, read);
                if (operand.getNodeMetaData(DYNAMIC_RESOLUTION) != null) storeType(operand, getType(read));
            }

            ClassNode operandType = getType(operand);
            boolean isPostfix = (origin instanceof PostfixExpression);
            String name = (operator == PLUS_PLUS ? "next" : operator == MINUS_MINUS ? "previous" : null);
            // GROOVY-12625: pass a stand-in for a subscript operand; findMethodOrFail takes a
            // binary expression for the operator call and would replace its getAt target
            Expression receiver = operand;
            if (operand instanceof BinaryExpression) {
                receiver = varX("_dummy_", operandType);
                receiver.setSourcePosition(operand);
            }

            if (name != null && isNumberType(operandType)) {
                if (!isPrimitiveType(operandType)) {
                    MethodNode node = findMethodOrFail(varX("_dummy_", operandType), operandType, name);
                    if (node != null) {
                        storeTargetMethod(origin, node);
                        ClassNode widened = getMathWideningClassNode(operandType);
                        recordPrefixOrPostfixWrite(origin, operand, widened);
                        storeType(origin, isPostfix ? operandType : widened);
                        return;
                    }
                }
                recordPrefixOrPostfixWrite(origin, operand, operandType);
                storeType(origin, operandType);
                return;
            }
            if (name != null && operandType.isDerivedFrom(Number_TYPE)) {
                // special case for numbers, improve type checking as we can expect ++ and -- to return the same type
                MethodNode node = findMethodOrFail(receiver, operandType, name);
                if (node != null) {
                    storeTargetMethod(origin, node);
                    storeEnclosingInstanceOfOperand(origin, node, receiver, operandType);
                    ClassNode widened = getMathWideningClassNode(operandType);
                    recordPrefixOrPostfixWrite(origin, operand, widened);
                    storeType(origin, widened);
                    return;
                }
            }
            if (name == null) {
                addUnsupportedPreOrPostfixExpressionError(origin);
                return;
            }

            MethodNode node = findMethodOrFail(receiver, operandType, name);
            if (node != null) {
                storeTargetMethod(origin, node);
                storeEnclosingInstanceOfOperand(origin, node, receiver, operandType);
                ClassNode nextType = inferReturnTypeGenerics(operandType, node, ArgumentListExpression.EMPTY_ARGUMENTS);
                recordPrefixOrPostfixWrite(origin, operand, nextType);
                storeType(origin, isPostfix ? operandType : nextType);
            }
        } finally {
            if (token.isPresent()) typeCheckingContext.popEnclosingBinaryExpression();
        }
    }

    private void recordPrefixOrPostfixWrite(final Expression origin, final Expression operand, final ClassNode writtenType) {
        BinaryExpression rewrite = typeCheckingContext.getEnclosingBinaryExpression();
        if (rewrite != null) {
            rewrite.setSourcePosition(origin);
            checkWildcardWriteTarget(rewrite, operand, origin, writtenType);
        }
        if (operand instanceof VariableExpression variable) {
            Variable accessed = variable.getAccessedVariable();
            if (accessed instanceof VariableExpression || accessed instanceof Parameter) {
                ClassNode originType = getOriginalDeclarationType(operand);
                if (!isNumberType(originType)) {
                    if (!checkCompatibleAssignmentTypes(originType, writtenType, origin)) {
                        BinaryExpression assignment = rewrite != null ? rewrite : assignX(operand, origin, origin);
                        if (!extension.handleIncompatibleAssignment(originType, writtenType, assignment)) {
                            addAssignmentError(originType, writtenType, origin);
                        }
                    } else if (!hasGStringStringError(originType, writtenType, origin)) {
                        checkTypeGenerics(originType, writtenType, origin);
                    }
                }
                ClassNode assignedType = writtenType;
                if (isPrimitiveType(originType) && getWrapper(originType).equals(assignedType)) {
                    assignedType = originType;
                } else if (!implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(assignedType), wrapTypeIfNecessary(originType))) {
                    assignedType = originType;
                }
                if (typeCheckingContext.ifElseForWhileAssignmentTracker != null) {
                    VariableExpression targetVar = accessed instanceof Parameter
                            ? new ParameterVariableExpression((Parameter) accessed) : (VariableExpression) accessed;
                    recordAssignment(targetVar, assignedType);
                }
                Variable target = findTargetVariable(variable);
                if (target instanceof ASTNode node) errorRecoveryNodes.remove(node);
                recordSharedVariableAssignment(operand, assignedType);
                Object operandTypeBefore = operand.getNodeMetaData(INFERRED_TYPE);
                storeType(operand, assignedType);
                if (operand != accessed) {
                    if (operandTypeBefore != null) {
                        operand.putNodeMetaData(INFERRED_TYPE, operandTypeBefore);
                    } else {
                        operand.removeNodeMetaData(INFERRED_TYPE);
                    }
                }
            }
        }
    }

    private static ClassNode getMathWideningClassNode(final ClassNode type) {
        if (isPrimitiveByte(type) || isPrimitiveShort(type) || isPrimitiveInt(type)) {
            return int_TYPE;
        }
        if (isWrapperByte(type) || isWrapperShort(type) || isWrapperInteger(type)) {
            return Integer_TYPE;
        }
        if (isPrimitiveFloat(type)) {
            return double_TYPE;
        }
        if (isWrapperFloat(type)) {
            return Double_TYPE;
        }
        return type;
    }

    private void negativeOrPositiveUnary(final Expression expression, final String name) {
        ClassNode type = getType(expression);
        ClassNode typeRe = type.redirect();
        ClassNode resultType;
        if (isDoubleCategory(getUnwrapper(typeRe))) {
            resultType = type;
        } else if (typeRe.equals(ArrayList_TYPE)) {
            resultType = ArrayList_TYPE;
        } else {
            MethodNode mn = findMethodOrFail(expression, type, name);
            if (mn != null) {
                resultType = mn.getReturnType();
            } else {
                resultType = type;
            }
        }
        storeType(expression, resultType);
    }

    /** {@inheritDoc} */
    @Override
    public void visitExpressionStatement(final ExpressionStatement statement) {
        typeCheckingContext.pushTemporaryTypeInfo();
        super.visitExpressionStatement(statement);
        popTemporaryTypeInfoKeepingAssignments();
    }

    /** {@inheritDoc} */
    @Override
    public void visitDoWhileLoop(final DoWhileStatement loop) {
        typeCheckingContext.pushTemporaryTypeInfo(); // the condition does not narrow after the loop
        super.visitDoWhileLoop(loop);
        popTemporaryTypeInfoKeepingAssignments();
    }

    /**
     * Discards the innermost temporary type information but keeps, in the enclosing one, which of its variables
     * were assigned, as an assignment cancels what an instanceof check told about a variable.
     */
    private void popTemporaryTypeInfoKeepingAssignments() {
        Map<?,List<ClassNode>> tti = typeCheckingContext.temporaryIfBranchTypeInformation.pop();
        if (!tti.isEmpty() && !typeCheckingContext.temporaryIfBranchTypeInformation.isEmpty()) {
            tti.forEach((key, tempTypes) -> {
                if (tempTypes.contains(VOID_TYPE))
                    typeCheckingContext.peekTemporaryTypeInfo(key).add(VOID_TYPE);
            });
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitReturnStatement(final ReturnStatement statement) {
        if (typeCheckingContext.getEnclosingClosure() == null) {
            MethodNode method = typeCheckingContext.getEnclosingMethod();
            if (method != null && !method.isVoidMethod() && !method.isDynamicReturnType()) {
                applyTargetType(method.getReturnType(), statement.getExpression()); // GROOVY-10660
            }
        }
        super.visitReturnStatement(statement);
        returnListener.returnStatementAdded(statement);
    }

    /**
     * Validates the current return statement against the enclosing closure or method.
     */
    protected ClassNode checkReturnType(final ReturnStatement statement) {
        Expression expression = statement.getExpression();
        var type = statement.isReturningNullOrVoid() ? VOID_TYPE : getType(expression); // GROOVY-11685

        TypeCheckingContext.EnclosingClosure enclosingClosure = typeCheckingContext.getEnclosingClosure();
        if (enclosingClosure != null) {
            if (enclosingClosure.getClosureExpression().getNodeMetaData(INFERRED_TYPE) != null) return null; // re-visit

            ClassNode inferredReturnType = getInferredReturnType(enclosingClosure.getClosureExpression());
            // GROOVY-9995: return ctor call with diamond operator
            if (expression instanceof ConstructorCallExpression) {
                inferDiamondType((ConstructorCallExpression) expression, inferredReturnType != null ? inferredReturnType : /*GROOVY-10080:*/dynamicType());
            }
            if (inferredReturnType != null
                    && inferredReturnType.equals(type)
                    && inferredReturnType.isUsingGenerics()
                    && !GenericsUtils.hasUnresolvedGenerics(inferredReturnType)
                    && hasIncompatibleGenerics(inferredReturnType, wrapTypeIfNecessary(type))
                    && isTypedByTarget(inferredReturnType, wrapTypeIfNecessary(type), expression)) {
                type = inferredReturnType; // a generic call or spread expression typed by the declared return type
            }
            if (inferredReturnType != null
                    && !inferredReturnType.equals(type)
                    && !isObjectType(inferredReturnType)
                    && !isPrimitiveVoid(inferredReturnType)
                    && !isPrimitiveBoolean(inferredReturnType)
                    && !GenericsUtils.hasUnresolvedGenerics(inferredReturnType)) {
                if (isStringType(inferredReturnType) && isGStringOrGStringStringLUB(type)) {
                    type = STRING_TYPE; // GROOVY-9971: convert GString to String at point of return
                } else if (statement.isReturningNullOrVoid() ? !isPrimitiveType(inferredReturnType) // GROOVY-7713, GROOVY-8202
                     : isCovariantReturn(inferredReturnType, type)) {
                    type = inferredReturnType; // GROOVY-8310, GROOVY-10082, GROOVY-10091, GROOVY-10128, GROOVY-10306: allow simple covariance
                } else if (!statement.isReturningNullOrVoid() && isPrimitiveType(inferredReturnType)
                        && checkReturnValue(inferredReturnType, type, expression, statement)) {
                    type = inferredReturnType; // GROOVY-12616: the value is converted to a primitive return type as by a method's return
                } else if (!statement.isReturningNullOrVoid() && type.isDerivedFrom(CLOSURE_TYPE) && isSAMType(inferredReturnType)
                        && isClosureCoercibleToSAM(inferredReturnType, type)) {
                    type = inferredReturnType; // GROOVY-12606: closure value is coerced to the SAM type at point of return
                } else if ((statement.isReturningNullOrVoid() || !isPrimitiveVoid(type)) && !extension.handleIncompatibleReturnType(statement, type)) {
                    // GROOVY-10277, GROOVY-11490: incompatible return statement (null for primitive or inconvertible type)
                    String value = (statement.isReturningNullOrVoid() ? "null" : "value of type " + prettyPrintValueType(type, expression));
                    String which = (enclosingClosure.getClosureExpression() instanceof LambdaExpression ? "lambda" : "closure");
                    addStaticTypeError("Cannot return " + value + " for " + which + " expecting " + prettyPrintType(inferredReturnType), expression);
                }
            }
            return type;
        }

        MethodNode enclosingMethod = typeCheckingContext.getEnclosingMethod();
        if (enclosingMethod != null && !enclosingMethod.isVoidMethod() && !enclosingMethod.isDynamicReturnType()) {
            ClassNode returnType = enclosingMethod.getReturnType();
            if (!isPrimitiveVoid(getUnwrapper(type)) && !checkReturnValue(returnType, type, expression, statement)) {
                if (!extension.handleIncompatibleReturnType(statement, type)) {
                    addStaticTypeError("Cannot return value of type " + prettyPrintValueType(type, expression) + " for method returning " + prettyPrintType(returnType), expression);
                }
            }
        }
        return null;
    }

    /**
     * Checks a value returned to {@code target}: the return type of a method, or the primitive
     * return type of the functional interface implemented by a closure, lambda or method reference.
     * A return converts its value as an assignment does, so the rules are those of
     * {@link StaticTypeCheckingSupport#checkCompatibleAssignmentTypes(ClassNode, ClassNode, Expression, boolean)
     * checkCompatibleAssignmentTypes}, followed by the assignment check for a list or map literal,
     * the generics check for a subtype or the loss-of-precision check for a number. Use this rather
     * than a separate set of rules, so that every kind of return accepts the same values.
     *
     * @param target    the type returned to
     * @param type      the type of the returned value
     * @param value     the returned value, or the method reference whose method returns it
     * @param statement the return statement, or {@code null} for a method reference
     * @return {@code false} if the types are incompatible, which the caller reports; a literal,
     *         generics or precision error is reported here and still returns {@code true}
     */
    private boolean checkReturnValue(final ClassNode target, final ClassNode type, final Expression value, final ReturnStatement statement) {
        boolean literal = statement != null && !target.isArray() && !isPrimitiveType(target) // arrays: see addPrecisionErrors
                && (value instanceof ListExpression || value instanceof MapExpression);
        if (!checkCompatibleAssignmentTypes(target, type, value, literal)) {
            return false;
        }
        if (literal && !implementsInterfaceOrIsSubclassOf(type, target)) {
            // GROOVY-12644: check a list or map literal as for "ReturnType x = literal"
            BinaryExpression dummy = assignX(varX("{target}", target), value, statement);
            ClassNode resultType = getResultType(target, ASSIGN, type, dummy);
            typeCheckAssignment(dummy, dummy.getLeftExpression(), target, value, resultType);
        } else if (implementsInterfaceOrIsSubclassOf(type, target)) {
            if (statement != null) {
                BinaryExpression dummy = assignX(varX("{target}", target), value, statement);
                ClassNode resultType = getResultType(target, ASSIGN, type, dummy); // GROOVY-10295
                checkTypeGenerics(target, resultType, value);
            }
        } else if (type.isDerivedFrom(CLOSURE_TYPE) && isSAMType(target) // GROOVY-12599: Closure<R> value for SAM type
                && !(value instanceof ClosureExpression || value instanceof MethodPointerExpression)
                && !isClosureCoercibleToSAM(target, type)) {
            return false;
        } else { // GROOVY-11623: check array items or number bounds
            addPrecisionErrors(target.redirect(), target, type, value);
        }
        return true;
    }

    /**
     * Checks that a value fits a target type without conversion: the (boxed) type of the value must
     * be the target type or a subtype of it, with compatible type arguments. Closures and lambdas use
     * this for the type of their return statements; method pointers and method references use it for
     * the return type of the referenced method when the functional interface returns a reference type.
     */
    private static boolean isCovariantReturn(final ClassNode target, final ClassNode type) {
        return GenericsUtils.buildWildcardType(wrapTypeIfNecessary(target)).isCompatibleWith(wrapTypeIfNecessary(type));
    }

    /**
     * Records a non-void return type for the current enclosing closure.
     */
    protected void addClosureReturnType(final ClassNode returnType) {
        if (returnType != null && !isPrimitiveVoid(returnType)) // GROOVY-8202
            typeCheckingContext.getEnclosingClosure().addReturnType(returnType);
    }

    @Override
    public void visitConstructorCallExpression(final ConstructorCallExpression call) {
        typeCheckingContext.pushEnclosingMethodCall(call);
        try {
            if (!extension.beforeMethodCall(call)) {
                ClassNode receiver;
                if (call.isThisCall()) {
                    receiver = makeThis();
                } else if (call.isSuperCall()) {
                    receiver = makeSuper();
                } else {
                    receiver = call.getType();
                }
                Expression arguments = call.getArguments();
                ArgumentListExpression argumentList = InvocationWriter.makeArgumentList(arguments);

                // visit functional arguments *after* method has been chosen
                visitMethodCallArguments(receiver, argumentList, false, null);
                final ClassNode[] argumentTypes = getArgumentTypes(argumentList);

                MethodNode ctor;
                // GROOVY-12484: a public constructor of an inaccessible type is still out of reach
                if (!call.isSpecialCall() && !hasAccessToClass(typeCheckingContext.getEnclosingClassNode(), receiver)) {
                    addStaticTypeError("Cannot access constructor of class: " + prettyPrintTypeName(receiver)
                            + " from class: " + prettyPrintTypeName(typeCheckingContext.getEnclosingClassNode()), call);
                    visitMethodCallArguments(receiver, argumentList, true, null);
                    checkForbiddenSpreadArgument(argumentList);
                    ctor = null;
                } else if (looksLikeNamedArgConstructor(receiver, argumentTypes)
                        && findMethod(receiver, "<init>", argumentTypes).isEmpty()
                        && findMethod(receiver, "<init>", init(argumentTypes)).size() == 1) {
                    ctor = typeCheckMapConstructor(call, receiver, arguments);
                } else {
                    ctor = findMethodOrFail(call, receiver, "<init>", argumentTypes);
                    visitMethodCallArguments(receiver, argumentList, true, ctor);
                    if (ctor != null) {
                        Parameter[] parameters = ctor.getParameters();
                        GenericsType[] typeParameters = ctor.getDeclaringClass().getGenericsTypes();
                        if (typeParameters != null) { // GROOVY-10283, GROOVY-10316, GROOVY-10482, GROOVY-10624, GROOVY-10698
                            Map<GenericsTypeName, GenericsType> context = extractGenericsConnectionsFromArguments(typeParameters, parameters, argumentList, receiver.getGenericsTypes());
                            if (!context.isEmpty()) parameters = Arrays.stream(parameters).map(p -> new Parameter(applyGenericsContext(context, p.getType()), p.getName())).toArray(Parameter[]::new);
                        }
                        resolvePlaceholdersFromImplicitTypeHints(argumentTypes, argumentList, parameters);
                        typeCheckMethodsWithGenericsOrFail(receiver, argumentTypes, ctor, call);
                        checkForbiddenSpreadArgument(argumentList, parameters);
                    } else {
                        checkForbiddenSpreadArgument(argumentList);
                    }
                }
                if (ctor != null) {
                    storeTargetMethod(call, ctor);
                    if (call.isUsingGenerics()) {
                        GenericsType[] typeParameters = ctor.getGenericsTypes();
                        if (typeParameters != null && typeParameters.length != call.getGenericsTypes().length) {
                            addStaticTypeError("Incorrect number of constructor type arguments; required " + typeParameters.length, call);
                        }
                    }
                }
            }

            // GROOVY-9327: check for AIC in STC method with non-STC enclosing class
            if (call.isUsingAnonymousInnerClass()) {
                ClassNode anonType = call.getType();
                ClassNode diamondTarget = GenericsUtils.diamondTargetOfAnonymousClass(anonType);
                if (diamondTarget != null && diamondTarget.getGenericsTypes() != null && diamondTarget.getGenericsTypes().length == 0) {
                    BinaryExpression enclosingBinaryExpression = typeCheckingContext.getEnclosingBinaryExpression();
                    ClassNode lType = null;
                    if (enclosingBinaryExpression != null && isAssignment(enclosingBinaryExpression.getOperation().getType())) {
                        lType = getType(enclosingBinaryExpression.getLeftExpression());
                    }
                    if (lType != null) { // assignment target type is the primary JLS 15.9.3 witness
                        inferDiamondType(call, lType);
                    }
                    if (diamondTarget.getGenericsTypes() != null && diamondTarget.getGenericsTypes().length == 0) {
                        // no target yet (or it was not enough): recover T from overrides so the AIC body is checked against a filled diamond
                        Map<String, ClassNode> spec = GenericsUtils.inferGenericsSpecFromOverrides(anonType, diamondTarget, Collections.emptyMap());
                        if (!spec.isEmpty()) {
                            GenericsUtils.applyGenericsSpec(diamondTarget, spec);
                        }
                    }
                }
                Set<MethodNode> methods = typeCheckingContext.methodsToBeVisited;
                if (!methods.isEmpty()) { // indicates specific methods have STC
                    typeCheckingContext.methodsToBeVisited = Collections.emptySet();

                    visitClass(anonType); // visit anon. inner class inline with method
                    anonType.putNodeMetaData(StaticTypeCheckingVisitor.class, Boolean.TRUE);

                    typeCheckingContext.methodsToBeVisited = methods;
                }
            }

            extension.afterMethodCall(call);
        } finally {
            typeCheckingContext.popEnclosingMethodCall();
        }
    }

    private boolean looksLikeNamedArgConstructor(final ClassNode receiver, final ClassNode[] argumentTypes) {
        if (argumentTypes.length == 1 || argumentTypes.length == 2 && argumentTypes[0].equals(receiver.getOuterClass())) {
            return isOrImplements(argumentTypes[argumentTypes.length - 1], MAP_TYPE);
        }
        return false;
    }

    /**
     * Selects and validates a synthetic map-style constructor target.
     */
    protected MethodNode typeCheckMapConstructor(final ConstructorCallExpression call, final ClassNode receiver, final Expression arguments) {
        MethodNode node = null;
        if (arguments instanceof TupleExpression texp) {
            List<Expression> expressions = texp.getExpressions();
            // should only get here with size = 2 when inner class constructor
            if (expressions.size() == 1 || expressions.size() == 2) {
                Expression expression = expressions.get(expressions.size() - 1);
                if (expression instanceof MapExpression argList) {
                    checkGroovyConstructorMap(call, receiver, argList);
                } // else entries are known only at runtime
                Parameter[] params = expressions.size() == 1
                        ? new Parameter[]{new Parameter(MAP_TYPE, "map")}
                        : new Parameter[]{new Parameter(receiver.redirect().getOuterClass(), "$p$"), new Parameter(MAP_TYPE, "map")};
                node = new ConstructorNode(Opcodes.ACC_PUBLIC, params, ClassNode.EMPTY_ARRAY, GENERATED_EMPTY_STATEMENT);
                node.setDeclaringClass(receiver);
                node.setSynthetic(true);
            }
        }
        return node;
    }

    /**
     * Returns the inferred argument types for the supplied argument list.
     */
    protected ClassNode[] getArgumentTypes(final ArgumentListExpression argumentList) {
        return argumentList.getExpressions().stream().map(exp -> {
            if (isNullConstant(exp)) return UNKNOWN_PARAMETER_TYPE;
            ClassNode type = getType(exp);
            if (exp instanceof MethodReferenceExpression && type != null) {
                // as a call argument, a method reference (::) is coerced only to a functional
                // interface (unlike assignment to a Closure-typed variable); mark it so overload
                // selection prefers a functional-interface parameter over a Closure parameter,
                // which would otherwise win the distance tie-break and then fail to coerce
                type.putNodeMetaData(StaticTypesMarker.METHOD_REFERENCE_TYPE, Boolean.TRUE);
            }
            IntPredicate arity = null;
            if (type != null && exp instanceof MethodPointerExpression) {
                arity = functorArity((MethodPointerExpression) exp);
            } else if (type != null && exp instanceof ClosureExpression) {
                arity = functorArity((ClosureExpression) exp);
            }
            if (arity != null) type.putNodeMetaData(StaticTypeCheckingSupport.FUNCTOR_ARITY, arity);
            return type;
        }).toArray(ClassNode[]::new);
    }

    /**
     * Returns the numbers of arguments a closure or lambda with declared parameters can be
     * called with, allowing for parameters with a default value and a trailing array, or
     * {@code null} for one with an implicit parameter, which can be called with none or one.
     */
    private static IntPredicate functorArity(final ClosureExpression closure) {
        Parameter[] parameters = closure.getParameters();
        if (parameters == null) return n -> n == 0; // "{ -> }"
        if (parameters.length == 0) return null;   // implicit "it"
        int max = parameters.length, min = 0;
        for (Parameter parameter : parameters) {
            if (!parameter.hasInitialExpression()) min += 1;
        }
        if (parameters[max - 1].getType().isArray()) {
            int least = Math.min(min, max - 1);
            return n -> n >= least;
        }
        int least = min;
        return n -> n >= least && n <= max;
    }

    /**
     * Returns the numbers of arguments a method reference or pointer can be called with,
     * as the methods of its name allow: their own parameters for a static method or a
     * bound receiver, one more (the receiver) for {@code Type::instanceMethod}; or
     * {@code null} if no method is known.
     */
    private IntPredicate functorArity(final MethodPointerExpression pointer) {
        List<FunctorSignature> signatures = functorSignatures(pointer);
        if (signatures == null) return null;

        BitSet counts = new BitSet();
        int varargsFrom = Integer.MAX_VALUE;
        for (FunctorSignature signature : signatures) {
            int count = signature.parameterTypes().length;
            counts.set(count);
            if (signature.varargs()) {
                varargsFrom = Math.min(varargsFrom, count - 1);
            }
        }
        int fromVarargs = varargsFrom;
        return n -> n >= fromVarargs || counts.get(n);
    }

    /**
     * Returns the parameter types of each method or constructor a method reference or pointer
     * can call: their own parameters for a static method, a constructor or a bound receiver,
     * preceded by the receiver for {@code Type::instanceMethod}; or {@code null} if no method
     * is known.
     */
    private List<FunctorSignature> functorSignatures(final MethodPointerExpression pointer) {
        if (!(pointer.getMethodName() instanceof ConstantExpression)) return null;
        String name = pointer.getMethodName().getText();
        Expression receiver = pointer.getExpression();
        boolean typeReceiver = receiver instanceof ClassExpression;
        ClassNode receiverType = typeReceiver ? receiver.getType() : getType(receiver);
        if (receiverType == null) return null;
        receiverType = wrapTypeIfNecessary(receiverType);

        List<MethodNode> methods = new ArrayList<>();
        if ("new".equals(name)) {
            if (receiverType.isArray()) return Collections.singletonList(new FunctorSignature(new ClassNode[]{int_TYPE}, false, null, null));
            methods.addAll(receiverType.getDeclaredConstructors());
            typeReceiver = false;
        } else {
            methods.addAll(findMethodsWithGenerated(receiverType, name));
            methods.addAll(findDGMMethodsForClassNode(getSourceUnit().getClassLoader(), receiverType, name));
        }
        if (methods.isEmpty()) return null;

        // the receiver of Type::instanceMethod with the type parameters of its class, so that
        // they take their type arguments from the functional interface
        ClassNode declaredReceiverType = receiverType;
        if (receiverType.getGenericsTypes() == null && receiverType.redirect().getGenericsTypes() != null) {
            declaredReceiverType = receiverType.getPlainNodeReference();
            declaredReceiverType.setGenericsTypes(receiverType.redirect().getGenericsTypes());
        }

        List<FunctorSignature> signatures = new ArrayList<>(methods.size());
        for (MethodNode method : methods) {
            ClassNode[] parameterTypes;
            boolean varargs;
            if (typeReceiver && method instanceof ExtensionMethodNode extension && !extension.isStaticExtension()) {
                method = extension.getExtensionMethodNode(); // its first parameter is the receiver
                parameterTypes = extractTypesFromParameters(method.getParameters());
                varargs = parameterTypes.length > 1 && parameterTypes[parameterTypes.length - 1].isArray();
            } else {
                parameterTypes = extractTypesFromParameters(method.getParameters());
                varargs = parameterTypes.length > 0 && parameterTypes[parameterTypes.length - 1].isArray();
                if (typeReceiver && !method.isStatic()) {
                    ClassNode[] withReceiver = new ClassNode[parameterTypes.length + 1];
                    withReceiver[0] = declaredReceiverType;
                    System.arraycopy(parameterTypes, 0, withReceiver, 1, parameterTypes.length);
                    parameterTypes = withReceiver;
                }
            }
            signatures.add(new FunctorSignature(parameterTypes, varargs, method.getGenericsTypes(),
                    method instanceof ConstructorNode ? null : method.getReturnType()));
        }
        return signatures;
    }

    /**
     * The parameter types a method reference or pointer can be called with, whether the
     * last is a varargs parameter, and the type parameters and declared return type of the
     * method, if any.
     */
    @SuppressWarnings("java:S6218") // internal data carrier; equals/hashCode/toString are never used
    private record FunctorSignature(ClassNode[] parameterTypes, boolean varargs, GenericsType[] typeParameters, ClassNode returnType) {
        /**
         * The type of the parameter that takes argument {@code i} of {@code argumentTypes}:
         * the component type of a varargs parameter, unless one array is given for it.
         */
        ClassNode parameterTypeFor(final int i, final ClassNode[] argumentTypes) {
            int count = parameterTypes.length;
            ClassNode parameterType = parameterTypes[Math.min(i, count - 1)];
            if (varargs && i >= count - 1 && !(argumentTypes.length == count
                    && argumentTypes[i] != null && argumentTypes[i].isArray())) {
                parameterType = parameterType.getComponentType();
            }
            return parameterType;
        }
    }

    /**
     * Returns the methods a method reference or pointer names that can be called with the
     * parameter types of a SAM: they take that many arguments, and each SAM parameter type is
     * assignable to the method's parameter, or to the component type of its varargs parameter.
     * A SAM parameter type that is not resolved is not checked, and a parameter type of the
     * method that is not resolved is checked by its class only, but a type
     * parameter of the method that the SAM parameter types determine must be within its
     * bounds. Returns {@code null} if the functor's methods are not known.
     */
    private List<FunctorSignature> fittingSignatures(final MethodPointerExpression pointer, final ClassNode[] samParameterTypes) {
        List<FunctorSignature> signatures = functorSignatures(pointer);
        if (signatures == null) return null;
        int n = samParameterTypes.length;
        List<FunctorSignature> fitting = new ArrayList<>();
        for (FunctorSignature functor : signatures) {
            int count = functor.parameterTypes().length;
            if (n != count && !(functor.varargs() && n >= count - 1)) continue;
            // the type arguments of the receiver of Type::instanceMethod, from the first SAM parameter
            Map<GenericsTypeName, GenericsType> receiverSpec = new HashMap<>();
            if (n > 0 && count > 0 && samParameterTypes[0] != null && !GenericsUtils.hasUnresolvedGenerics(samParameterTypes[0])
                    && !functor.parameterTypes()[0].isGenericsPlaceHolder() && !functor.parameterTypes()[0].isArray()
                    && GenericsUtils.hasUnresolvedGenerics(functor.parameterTypes()[0])) {
                extractGenericsConnections(receiverSpec, wrapTypeIfNecessary(samParameterTypes[0]), functor.parameterTypes()[0]);
                receiverSpec.values().removeIf(value -> value.isWildcard() || value.isPlaceholder());
                if (functor.typeParameters() != null) { // a type parameter of the method takes its type from every parameter
                    for (GenericsType tp : functor.typeParameters()) receiverSpec.remove(new GenericsTypeName(tp.getName()));
                }
            }
            boolean fits = true;
            for (int i = 0; i < n && fits; i += 1) {
                ClassNode samParameterType = samParameterTypes[i];
                ClassNode parameterType = functor.parameterTypeFor(i, samParameterTypes);
                if (i > 0 && !receiverSpec.isEmpty()) parameterType = applyGenericsContext(receiverSpec, parameterType);
                if (samParameterType == null || GenericsUtils.hasUnresolvedGenerics(samParameterType)) continue;
                if (GenericsUtils.hasUnresolvedGenerics(parameterType)) {
                    // a parameterized type such as List<T> is checked by its class
                    if (parameterType.isGenericsPlaceHolder() || parameterType.isArray()) continue;
                    parameterType = parameterType.getPlainNodeReference();
                }
                fits = isAssignableTo(wrapTypeIfNecessary(samParameterType), wrapTypeIfNecessary(parameterType));
            }
            if (fits && functor.typeParameters() != null) {
                Map<GenericsTypeName, GenericsType> spec = new HashMap<>();
                for (int i = 0; i < n; i += 1) {
                    ClassNode samParameterType = samParameterTypes[i];
                    ClassNode parameterType = functor.parameterTypeFor(i, samParameterTypes);
                    if (samParameterType != null && !GenericsUtils.hasUnresolvedGenerics(samParameterType)
                            && GenericsUtils.hasUnresolvedGenerics(parameterType)) {
                        extractGenericsConnections(spec, wrapTypeIfNecessary(samParameterType), parameterType);
                    }
                }
                spec.values().removeIf(value -> value.isWildcard() || value.isPlaceholder());
                fits = keepsBounds(functor.typeParameters(), spec);
            }
            if (fits) fitting.add(functor);
        }
        return fitting;
    }

    private Map<VariableExpression, ClassNode> scanVars(final ClosureExpression expr) {
        Map<VariableExpression, ClassNode> varTypes = new HashMap<>();

        GroovyCodeVisitor visitor = new VariableExpressionTypeMemoizer(varTypes, true);
        if (expr.isParameterSpecified()) {
            for (Parameter p : expr.getParameters()) {
                if (p.hasInitialExpression()) {
                    p.getInitialExpression().visit(visitor);
                }
            }
        }
        expr.getCode().visit(visitor);

        return varTypes;
    }

    /** {@inheritDoc} */
    @Override
    public void visitClosureExpression(final ClosureExpression expression) {
        Map<VariableExpression, ClassNode> varTypes = scanVars(expression);
        Map<VariableExpression, List<ClassNode>> oldTracker = pushAssignmentTracking();
        SharedVariableCollector collector = new SharedVariableCollector(getSourceUnit());
        expression.visit(collector); // collect every variable expression the closure references
        Set<VariableExpression> closureSharedVariables = collector.getClosureSharedExpressions();

        Map<VariableExpression, Map<StaticTypesMarker, Object>> variableMetadata = new HashMap<>();
        if (!closureSharedVariables.isEmpty()) {
            // GROOVY-6921: do getType in order to update closure shared variables
            // whose types are inferred thanks to closure parameter type inference
            for (VariableExpression vexp : closureSharedVariables) getType(vexp);
            saveVariableExpressionMetadata(closureSharedVariables, variableMetadata);
        }

        // perform visit
        typeCheckingContext.pushEnclosingClosureExpression(expression);
        DelegationMetadata dmd = getDelegationMetadata(expression);
        if (dmd != null) {
            typeCheckingContext.delegationMetadata = newDelegationMetadata(dmd.getType(), dmd.getStrategy());
        } else {
            typeCheckingContext.delegationMetadata = newDelegationMetadata(typeCheckingContext.getEnclosingClassNode(), Closure.OWNER_FIRST);
        }
        Map<Variable, ClassNode> typesBeforeClosure = readSharedVariablesAsCommonTypes(expression.getCode());
        try {
            expression.getCode().visit(this);
            returnAdder.visitMethod(new MethodNode("dummy", 0, OBJECT_TYPE, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, expression.getCode()));
        } finally {
            restoreSharedVariableTypes(typesBeforeClosure);
            typeCheckingContext.delegationMetadata = typeCheckingContext.delegationMetadata.getParent();
        }
        TypeCheckingContext.EnclosingClosure enclosingClosure = typeCheckingContext.popEnclosingClosure();
        if (!enclosingClosure.getReturnTypes().isEmpty()) { // populated by ReturnAdder
            ClassNode returnType = lowestUpperBound(enclosingClosure.getReturnTypes());
            storeInferredReturnType(expression, wrapTypeIfNecessary(returnType));
            ClassNode closureType = wrapClosureType(returnType);
            // keep the parameter count for overload selection when the closure is checked again
            closureType.putNodeMetaData(CLOSURE_ARGUMENTS, closureParameterCount(expression));
            storeType(expression, closureType);
        }

        // check types of closure shared variables for change
        if (isSecondPassNeededForControlStructure(varTypes, oldTracker)) {
            visitClosureExpression(expression);
        }

        // restore original metadata
        restoreVariableExpressionMetadata(variableMetadata);
        for (Parameter parameter : getParametersSafe(expression)) {
            typeCheckingContext.controlStructureVariables.remove(parameter);
            // GROOVY-10072: visit param default argument expression if present
            if (parameter.hasInitialExpression()) {
                Map<Variable, ClassNode> typesBeforeDefault = readSharedVariablesAsCommonTypes(parameter.getInitialExpression());
                try {
                    visitInitialExpression(parameter.getInitialExpression(), varX(parameter), parameter);
                } finally {
                    restoreSharedVariableTypes(typesBeforeDefault);
                }
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitMethodPointerExpression(final MethodPointerExpression expression) {
        super.visitMethodPointerExpression(expression);
        // A query marks a method pointer so it stays a Groovy pointer. The
        // pointer coerces its arguments. A SAM bridge would cast them.
        if (expression.getNodeMetaData(StaticTypesMarker.DYNAMIC_RESOLUTION) != null) {
            storeType(expression, CLOSURE_TYPE);
            return;
        }
        Expression nameExpr = expression.getMethodName();
        if (nameExpr instanceof ConstantExpression
                && isStringType(getType(nameExpr))) {
            String nameText = nameExpr.getText();

            if ("new".equals(nameText)) {
                ClassNode type = getType(expression.getExpression());
                if (isClassClassNodeWrappingConcreteType(type)){
                    type = type.getGenericsTypes()[0].getType();
                    storeType(expression,wrapClosureType(type));
                    // GROOVY-11385: check if create possible
                    if (type.isAbstract() && !type.isArray())
                        addStaticTypeError("Cannot instantiate the type " +
                                    prettyPrintTypeName(type), expression);
                    // GROOVY-10930: check constructor reference
                    ClassNode[] signature = expression.getNodeMetaData(CLOSURE_ARGUMENTS);
                    if (signature != null) { Expression[] mocks = Arrays.stream(signature)
                            .map(t -> typedValueExpression(t)).toArray(Expression[]::new);
                        Expression dummy = ctorX(type, args(mocks));
                        dummy.setSourcePosition(expression);
                        dummy.visit(this);
                    }
                }
                return;
            }

            List<Receiver<String>> receivers = new ArrayList<>();
            addReceivers(receivers, makeOwnerList(expression.getExpression()), false);

            ClassNode receiverType = null;
            List<MethodNode> candidates = EMPTY_METHODNODE_LIST;
            for (Receiver<String> currentReceiver : receivers) {
                receiverType = wrapTypeIfNecessary(currentReceiver.getType());

                candidates = removeInheritedPrivateMethods(findMethodsWithGenerated(receiverType, nameText), receiverType, getDeclaredType(expression.getExpression()), false);
                // GROOVY-10741: check for reference to a property node's method
                MethodNode generated = findPropertyMethod(receiverType, nameText);
                if (generated != null && candidates.stream().noneMatch(m -> m.getName().equals(generated.getName()))) {
                    candidates.add(generated);
                }
                candidates.addAll(findDGMMethodsForClassNode(getSourceUnit().getClassLoader(), receiverType, nameText));

                if (candidates.size() > 1) {
                    candidates = filterMethodCandidates(candidates, expression.getExpression(), expression.getNodeMetaData(CLOSURE_ARGUMENTS));
                }
                if (!candidates.isEmpty()) {
                    break;
                }
            }

            ClassNode enclosingInstanceOfReceiver = null;
            if (candidates.isEmpty() && receiverType != null && !(expression.getExpression() instanceof ClassExpression)) {
                // GROOVY-12510: dynamic Groovy looks a method that the receiver lacks up on its enclosing instance, from the nearest one out
                for (ClassNode type = receiverType; !hasNoEnclosingInstance(type) && (type = type.getOuterClass()) != null; ) {
                    List<MethodNode> outerMethods = removeInheritedPrivateMethods(findMethodsWithGenerated(type, nameText), type, null, false);
                    if (outerMethods.size() > 1) {
                        outerMethods = filterMethodCandidates(outerMethods, expression.getExpression(), expression.getNodeMetaData(CLOSURE_ARGUMENTS));
                    }
                    if (!outerMethods.isEmpty()) {
                        enclosingInstanceOfReceiver = receiverType;
                        receiverType = type;
                        candidates = outerMethods;
                        break;
                    }
                }
            }
            expression.putNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER, enclosingInstanceOfReceiver); // not kept from an earlier visit

            if (candidates.isEmpty()) {
                candidates = extension.handleMissingMethod(
                    getType(expression.getExpression()), nameText, null, null, null);
            } else if (candidates.size() > 1) {
                candidates = extension.handleAmbiguousMethods(candidates, expression);
            }

            if (!candidates.isEmpty()) {
                ClassNode[] arguments = expression.getNodeMetaData(CLOSURE_ARGUMENTS);
                if (asBoolean(arguments) && missesGenericsTypes(receiverType) // GROOVY-10984
                                         && expression.getExpression() instanceof ClassExpression) {
                    receiverType = GenericsUtils.parameterizeType(arguments[0], receiverType); // GROOVY-11241
                }

                ClassNode ownerType = receiverType;
                ClassNode targetSAM = expression.getNodeMetaData(PARAMETER_TYPE);
                // a method pointer is not given the SAM parameter types, so its methods stay
                // selected at run time; they are used only to resolve a returned type parameter
                ClassNode[] samArguments = arguments != null || expression instanceof MethodReferenceExpression
                        || !isSAMType(targetSAM) ? arguments : GenericsUtils.parameterizeSAM(targetSAM).getV1();
                // GROOVY-12716: only the methods that these parameter types can select are returned from
                List<MethodNode> selectable = samArguments != arguments ? findSelectableMethods(expression, ownerType, candidates, samArguments) : candidates;
                List<ClassNode> returnTypes = candidates.stream()
                        .peek(candidate -> checkOrMarkPrivateAccess(expression, candidate)) // GROOVY-11365
                        .filter(selectable::contains)
                        .map (candidate -> {
                            ClassNode returnType = candidate.getReturnType();
                            if (!isStaticInContext(candidate) // GROOVY-11683
                                    && GenericsUtils.hasUnresolvedGenerics(returnType)) {
                                Map<GenericsTypeName, GenericsType> spec = new HashMap<>(); // GROOVY-11364
                                extractGenericsConnections(spec, ownerType, candidate.getDeclaringClass());
                                returnType = applyGenericsContext(spec, returnType);
                            }
                            if (returnType.isGenericsPlaceHolder() && asBoolean(samArguments)) { // GROOVY-12623
                                returnType = resolveMethodReferenceReturnType(expression, candidate, returnType, samArguments);
                            }
                            return returnType;
                        })
                        .collect(Collectors.toList());
                ClassNode returnType = returnTypes.stream().reduce(WideningCategories::lowestUpperBound).get();
                storeType(expression, wrapClosureType(returnType));
                // GROOVY-10858: check method return type
                if (isSAMType(targetSAM)) {
                    ClassNode samReturnType = GenericsUtils.parameterizeSAM(targetSAM).getV2();
                    // GROOVY-12607: a reference type takes the value unconverted, from any overload that returns a compatible type;
                    // not its type arguments, which for an argument of a generic method may be bounds standing in for type parameters
                    if (isPrimitiveType(samReturnType) ? !isPrimitiveVoid(samReturnType) && !returnType.isGenericsPlaceHolder() && !checkReturnValue(samReturnType, returnType, expression, null)
                            : returnTypes.stream().noneMatch(type -> type.isGenericsPlaceHolder() || isCovariantReturn(samReturnType.getPlainNodeReference(), type))) { // TODO: ext.handleIncompatibleReturnType
                        addStaticTypeError("Invalid return type: " + prettyPrintType(returnType) + " is not convertible to " + prettyPrintType(samReturnType), expression);
                    }
                }
                expression.putNodeMetaData(MethodNode.class, candidates);

                if (asBoolean(arguments)) {
                    ClassNode[] parameters = collateMethodReferenceParameterTypes(expression, candidates.get(0));
                    for (int i = 0; i < arguments.length; i += 1) {
                        ClassNode at = arguments[i];
                        ClassNode pt = parameters[Math.min(i, parameters.length - 1)];
                        if (!pt.equals(at) && (at.isInterface() ? pt.implementsInterface(at) : pt.isDerivedFrom(at)))
                            arguments[i] = pt; // GROOVY-10734, GROOVY-10807, GROPOVY-11026: expected type is refined
                    }
                }
            } else if (!(expression instanceof MethodReferenceExpression)
                    || this.getClass() == StaticTypeCheckingVisitor.class) {
                ClassNode type = wrapTypeIfNecessary(getType(expression.getExpression()));
                if (isClassClassNodeWrappingConcreteType(type)) type = type.getGenericsTypes()[0].getType();
                addStaticTypeError("Cannot find matching method " + prettyPrintTypeName(type) + "#" + nameText + ". Please check if the declared type is correct and if the method exists.", nameExpr);
            }
        }
    }

    /**
     * Finds the methods that a method pointer can call for values of the parameter types of the
     * functional interface it implements. It selects its method at run time from the argument
     * values, so these are the best match for the parameter types and any method with narrower
     * parameter types, which a value of a subtype selects. A method that takes the arguments only
     * by converting them, such as {@code abs(long)} for an {@code Integer}, is not selected while
     * {@code abs(int)} exists.
     *
     * @return the methods, or all the candidates if the parameter types select none of them
     *         or an instance method referenced through its class takes the first as its receiver
     */
    private static List<MethodNode> findSelectableMethods(final MethodPointerExpression expression, final ClassNode receiverType,
                                                          final List<MethodNode> candidates, final ClassNode[] arguments) {
        if (expression.getExpression() instanceof ClassExpression && candidates.stream().anyMatch(candidate -> !candidate.isStatic())) {
            return candidates;
        }
        List<MethodNode> bestMatches = chooseBestMethod(receiverType, candidates, arguments);
        List<MethodNode> selectable = candidates.stream()
                .filter(candidate -> bestMatches.contains(candidate) || takesSubtypesOf(candidate.getParameters(), arguments))
                .collect(Collectors.toList());
        return selectable.isEmpty() ? candidates : selectable;
    }

    private static boolean takesSubtypesOf(final Parameter[] parameters, final ClassNode[] types) {
        if (parameters.length != types.length) return false;
        for (int i = 0, n = parameters.length; i < n; i += 1) {
            if (!implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(parameters[i].getType()), wrapTypeIfNecessary(types[i]))) return false;
        }
        return true;
    }

    /**
     * Resolves a type parameter of the referenced method that the method returns, from the
     * parameter types of the functional interface. The method's parameters take the functional
     * interface's parameters, after the receiver for an instance method referenced through its
     * class, or after the self parameter for an extension method referenced through an instance.
     *
     * @return the type argument, or {@code returnType} if it cannot be resolved
     */
    private static ClassNode resolveMethodReferenceReturnType(final MethodPointerExpression expression, final MethodNode candidate,
                                                              final ClassNode returnType, final ClassNode[] arguments) {
        boolean referenceThroughClass = expression.getExpression() instanceof ClassExpression;
        MethodNode method = candidate;
        int offset = 0; // index of the functional interface parameter given to the method's first parameter
        if (candidate instanceof ExtensionMethodNode extension && !extension.isStaticExtension()) {
            method = extension.getExtensionMethodNode(); // the self parameter comes first
            if (!referenceThroughClass) offset = -1; // the receiver is the self parameter
        } else if (!candidate.isStatic() && referenceThroughClass) {
            offset = 1; // the first parameter is the receiver
        }
        Parameter[] parameters = method.getParameters();
        Map<GenericsTypeName, GenericsType> spec = new HashMap<>();
        for (int i = Math.max(0, -offset), n = parameters.length; i < n && i + offset < arguments.length; i += 1) {
            ClassNode parameterType = parameters[i].getType();
            ClassNode argumentType = wrapTypeIfNecessary(arguments[i + offset]);
            if (parameterType.isArray() && !argumentType.isArray() && i == n - 1) {
                parameterType = parameterType.getComponentType(); // variadic
            }
            extractGenericsConnections(spec, argumentType, parameterType);
        }
        ClassNode resolved = applyGenericsContext(spec, returnType);
        return resolved.isGenericsPlaceHolder() ? returnType : resolved;
    }

    private static Expression typedValueExpression(final ClassNode type) {
        if (isObjectType(type) && !type.isGenericsPlaceHolder()) {
            return nullX(); // GROOVY-10971: unknown argument type
        }
        return castX(type, defaultValueX(type));
    }

    /**
     * Returns the number of parameters a closure declares: 0 for "{ -> }" and -1 for
     * an implicit parameter, which can be called with none or one.
     */
    private static int closureParameterCount(final ClosureExpression closure) {
        Parameter[] parameters = closure.getParameters();
        return parameters == null ? 0 : parameters.length == 0 ? -1 : parameters.length;
    }

    private static ClassNode wrapClosureType(final ClassNode returnType) {
        return GenericsUtils.makeClassSafe0(CLOSURE_TYPE, wrapTypeIfNecessary(returnType).asGenericsType());
    }

    private static MethodNode findPropertyMethod(final ClassNode type, final String name) {
        for (ClassNode cn = type; cn != null; cn = cn.getSuperClass()) {
            for (PropertyNode pn : cn.getProperties()) {
                // only an accessor that Verifier will emit; an explicit one may have been dropped, e.g. one that is private and only inherited
                if (name.equals(pn.getGetterNameOrDefault())) {
                    if (!generatesPropertyGetter(pn, name)) return null;
                    MethodNode node = new MethodNode(name, Opcodes.ACC_PUBLIC | (pn.isStatic() ? Opcodes.ACC_STATIC : 0), pn.getType(), Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, null);
                    node.setDeclaringClass(pn.getDeclaringClass());
                    node.setSynthetic(true);
                    return node;
                } else if (name.equals(pn.getSetterNameOrDefault()) && !pn.isFinal()) {
                    if (pn.getSetterBlock() == null && (pn.isPrivate() || !needsGeneratedAccessor(cn, cn.getSetterMethod(name, false)))) return null;
                    MethodNode node = new MethodNode(name, Opcodes.ACC_PUBLIC | (pn.isStatic() ? Opcodes.ACC_STATIC : 0), VOID_TYPE, new Parameter[]{new Parameter(pn.getType(), pn.getName())}, ClassNode.EMPTY_ARRAY, null);
                    node.setDeclaringClass(pn.getDeclaringClass());
                    node.setSynthetic(true);
                    return node;
                }
            }
        }
        return null;
    }

    private List<MethodNode> filterMethodCandidates(final List<MethodNode> candidates, final Expression objectOrType, /*@Nullable*/ ClassNode[] signature) {
        List<MethodNode> result = filterMethodsByVisibility(candidates, typeCheckingContext.getEnclosingClassNode());
        // assignment or parameter target type may help reduce the list
        if (result.size() > 1) {
            ClassNode type = getType(objectOrType);
            if (!isClassClassNodeWrappingConcreteType(type)) {
                result = chooseBestMethod(type, result, signature);
            } else {
                type = type.getGenericsTypes()[0].getType(); // Class<Type> --> Type
                Map<Boolean, List<MethodNode>> staticAndNonStatic = result.stream().collect(Collectors.partitioningBy(this::isStaticInContext));

                result = new ArrayList<>(result.size());
                result.addAll(chooseBestMethod(type, staticAndNonStatic.get(Boolean.TRUE), signature));
                if (result.isEmpty() && !staticAndNonStatic.get(Boolean.FALSE).isEmpty()) { // GROOVY-11009
                    if (asBoolean(signature)) signature= Arrays.copyOfRange(signature, 1, signature.length);
                    result.addAll(chooseBestMethod(type, staticAndNonStatic.get(Boolean.FALSE), signature));
                }
            }
        }
        return result;
    }

    /**
     * Returns delegation metadata attached to the supplied closure expression.
     */
    protected DelegationMetadata getDelegationMetadata(final ClosureExpression expression) {
        return expression.getNodeMetaData(DELEGATION_METADATA);
    }

    private DelegationMetadata newDelegationMetadata(final ClassNode delegateType, final int resolveStrategy) {
        return new DelegationMetadata(delegateType, resolveStrategy, typeCheckingContext.delegationMetadata);
    }

    /**
     * Gives each closure shared variable that a closure or lambda uses and that is assigned values of
     * more than one type the common type of those types, see {@link #sharedVariableTypes}, and keeps the
     * {@code instanceof} checks made before the closure from narrowing it there, as they may no longer
     * hold when it runs; returns the types the variables had before.
     */
    private Map<Variable, ClassNode> readSharedVariablesAsCommonTypes(final ASTNode code) {
        if (sharedVariableTypes.isEmpty() && typeCheckingContext.temporaryIfBranchTypeInformation.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Variable, ClassNode> typesBefore = new IdentityHashMap<>();
        code.visit(new CodeVisitorSupport() {
            @Override
            public void visitVariableExpression(final VariableExpression variable) {
                Variable target = findTargetVariable(variable);
                if (variable.isClosureSharedVariable() && !getTemporaryTypesForExpression(variable).isEmpty()) {
                    narrowedSharedVariables.add(target);
                }
                ClassNode type = sharedVariableTypes.get(target);
                if (type != null && !typesBefore.containsKey(target)) {
                    typesBefore.put(target, (ClassNode) ((ASTNode) target).putNodeMetaData(INFERRED_TYPE, type));
                }
            }
        });
        if (!typesBefore.isEmpty()) {
            typeCheckingContext.pushTemporaryTypeInfo();
            typesBefore.keySet().forEach(target -> typeCheckingContext.peekTemporaryTypeInfo(target).add(VOID_TYPE));
        }
        return typesBefore;
    }

    /**
     * Records the type of a value assigned to a closure shared variable, after, for a parameter, the type of
     * the value it is passed: its declared type, or the type a closure parameter is inferred to have.
     */
    private void recordSharedVariableAssignment(final Expression target, final ClassNode type) {
        if (type != null && type != UNKNOWN_PARAMETER_TYPE // not null, GROOVY-10356
                && target instanceof VariableExpression variable && variable.isClosureSharedVariable()) {
            Variable accessed = findTargetVariable(variable);
            if (accessed instanceof Parameter parameter && !sharedVariableAssignments.containsKey(parameter)) {
                sharedVariableAssignments.put(parameter, new ArrayList<>(List.of(getType(new ParameterVariableExpression(parameter)))));
            }
            if (accessed instanceof VariableExpression || accessed instanceof Parameter) {
                sharedVariableAssignments.computeIfAbsent(accessed, k -> new ArrayList<>()).add(type);
            }
        }
    }

    /**
     * Gives the variables the types they had before the closure or lambda, unless it assigned them.
     */
    private void restoreSharedVariableTypes(final Map<Variable, ClassNode> typesBefore) {
        if (typesBefore.isEmpty()) return;
        Map<Object, List<ClassNode>> frame = typeCheckingContext.temporaryIfBranchTypeInformation.peek();
        typesBefore.forEach((target, type) -> {
            List<ClassNode> tempTypes = frame.get(target);
            tempTypes.remove(0); // the mark that kept checks made before the closure from narrowing the variable
            if (tempTypes.isEmpty()) frame.remove(target);
            ASTNode node = (ASTNode) target;
            if (node.getNodeMetaData(INFERRED_TYPE) == sharedVariableTypes.get(target)) {
                if (type != null) {
                    node.putNodeMetaData(INFERRED_TYPE, type);
                } else {
                    node.removeNodeMetaData(INFERRED_TYPE);
                }
            }
        });
        popTemporaryTypeInfoKeepingAssignments(); // an assignment the closure makes cancels what instanceof checks told
    }

    /**
     * Checks a method, constructor or initializer, then checks it again while a closure or lambda read
     * a closure shared variable that is assigned values of more than one type as another type than the
     * common type of those types: the closure may run when the variable holds a value of any of them.
     * Only the errors and warnings of the last check are reported.
     */
    private void checkWithSharedVariableTypes(final MethodNode method, final ASTNode code, final Runnable check) {
        Map<Variable, ClassNode> outerTypes = sharedVariableTypes;
        Map<Variable, List<ClassNode>> outerAssignments = sharedVariableAssignments;
        List<List<ClassNode>> outerTypesAdded = sharedVariableTypesAdded;
        Set<Variable> outerNarrowed = narrowedSharedVariables;
        Set<ASTNode> outerErrorRecovery = errorRecoveryNodes;
        Set<Variable> outerErrorRecoveryAssigned = errorRecoveryAssignedVariables;
        ErrorCollector errorCollector = typeCheckingContext.getErrorCollector();
        if (errorCollector == null) errorCollector = getSourceUnit().getErrorCollector();
        Set<Long> reportedErrors = new TreeSet<>(typeCheckingContext.reportedErrors);
        Set<SecondPassExpression> secondPassExpressions = new LinkedHashSet<>(typeCheckingContext.secondPassExpressions);
        sharedVariableTypes = Collections.emptyMap();
        Map<Variable, List<ClassNode>> seenAssignments = new IdentityHashMap<>();
        List<Map<Variable, ClassNode>> history = new ArrayList<>();
        boolean monotonic = false;
        try {
            for (int checks = 1; ; checks += 1) {
                sharedVariableAssignments = new IdentityHashMap<>();
                sharedVariableTypesAdded = new ArrayList<>();
                narrowedSharedVariables = Collections.newSetFromMap(new IdentityHashMap<>());
                errorRecoveryNodes = Collections.newSetFromMap(new IdentityHashMap<>());
                errorRecoveryAssignedVariables = Collections.newSetFromMap(new IdentityHashMap<>());
                ErrorCollector collector = new ErrorCollector(errorCollector.getConfiguration()) {
                    @Override
                    public void addError(final Message message) { // the tolerance applies once the errors are reported
                        addErrorAndContinue(message);
                    }
                };
                typeCheckingContext.pushErrorCollector(collector);
                typeCheckingContext.pushTemporaryTypeInfo(); // what a check finds, such as the type an assert gives a variable, is not known to the next
                try {
                    check.run();
                } catch (CompilationFailedException fatal) {
                    reportCheckResults(collector, errorCollector);
                    throw new MultipleCompilationErrorsException(errorCollector);
                } finally {
                    typeCheckingContext.popTemporaryTypeInfo();
                    typeCheckingContext.popErrorCollector();
                }
                sharedVariableAssignments.forEach((variable, assigned) -> {
                    if (assigned.size() > 1 || seenAssignments.containsKey(variable)) {
                        List<ClassNode> seen = seenAssignments.computeIfAbsent(variable, k -> new ArrayList<>());
                        for (ClassNode assignedType : assigned) {
                            if (seen.stream().noneMatch(existing -> sameSharedType(existing, assignedType))) {
                                seen.add(assignedType);
                            }
                        }
                    }
                });
                Map<Variable, ClassNode> types = computeSharedVariableTypes(monotonic, seenAssignments);
                int maxChecks = Math.max(16, sharedVariableAssignments.size() * 4 + 4);
                int hardMaxChecks = maxChecks + Math.max(4, sharedVariableAssignments.size() * 2);
                boolean converged = sameSharedTypeMap(types, sharedVariableTypes);
                if (!converged && !monotonic) {
                    Map<Variable, ClassNode> candidate = types;
                    if (history.stream().anyMatch(prev -> sameSharedTypeMap(prev, candidate))) {
                        monotonic = true;
                        types = computeSharedVariableTypes(true, seenAssignments);
                        converged = sameSharedTypeMap(types, sharedVariableTypes);
                    }
                }
                if (converged || checks >= hardMaxChecks) {
                    reportCheckResults(collector, errorCollector);
                    return;
                }
                if (checks >= maxChecks) {
                    if (!monotonic) {
                        monotonic = true;
                        types = computeSharedVariableTypes(true, seenAssignments);
                    }
                    // budget exhausted before convergence: widen any still-changing variable to its declared type until types stabilize
                    types.replaceAll((variable, type) -> {
                        if (sameSharedType(type, sharedVariableTypes.get(variable))) return type;
                        ClassNode declared = wildcardRawType(variable.getOriginType());
                        List<ClassNode> seen = seenAssignments.computeIfAbsent(variable, k -> new ArrayList<>());
                        if (seen.stream().noneMatch(existing -> sameSharedType(existing, declared))) {
                            seen.add(declared);
                        }
                        ClassNode widened = commonTypeOfAssignments(seen);
                        return widened != null ? widened : declared;
                    });
                }
                // check again, from the types the variables had before this check
                history.add(sharedVariableTypes);
                sharedVariableTypes = types;
                typeCheckingContext.reportedErrors.retainAll(reportedErrors);
                typeCheckingContext.secondPassExpressions.retainAll(secondPassExpressions);
                for (int i = sharedVariableTypesAdded.size() - 1; i >= 0; i -= 1) {
                    List<ClassNode> added = sharedVariableTypesAdded.get(i);
                    added.remove(added.size() - 1);
                }
                if (method != null) {
                    for (Parameter parameter : method.getParameters()) parameter.removeNodeMetaData(INFERRED_TYPE);
                    if (method.getNodeMetaData(RETURN_TYPES) instanceof List<?> returnTypes) returnTypes.clear();
                }
                if (code != null) code.visit(new CheckResultsRemover());
            }
        } finally {
            sharedVariableTypes = outerTypes;
            sharedVariableAssignments = outerAssignments;
            sharedVariableTypesAdded = outerTypesAdded;
            narrowedSharedVariables = outerNarrowed;
            errorRecoveryNodes = outerErrorRecovery;
            errorRecoveryAssignedVariables = outerErrorRecoveryAssigned;
        }
    }

    private Map<Variable, ClassNode> computeSharedVariableTypes(final boolean monotonic, final Map<Variable, List<ClassNode>> seenAssignments) {
        Map<Variable, ClassNode> types = new IdentityHashMap<>();
        sharedVariableAssignments.forEach((variable, assigned) -> {
            ClassNode type;
            if (monotonic || errorRecoveryAssignedVariables.contains(variable)) {
                if (assigned.size() <= 1 && !seenAssignments.containsKey(variable)) return;
                List<ClassNode> seen = seenAssignments.get(variable);
                type = seen != null ? commonTypeOfAssignments(seen) : commonTypeOfAssignments(assigned);
                if (type == null) type = sharedVariableTypes.get(variable);
            } else {
                type = commonTypeOfAssignments(assigned);
            }
            if (type == null && assigned.size() > 1 && narrowedSharedVariables.contains(variable)) {
                type = assigned.get(0);
            }
            if (type != null) types.put(variable, type);
        });
        if (monotonic) {
            sharedVariableTypes.forEach(types::putIfAbsent);
        } else {
            errorRecoveryAssignedVariables.forEach(variable -> {
                ClassNode previous = sharedVariableTypes.get(variable);
                if (previous != null) types.putIfAbsent(variable, previous);
            });
        }
        return types;
    }

    private static boolean sameSharedTypeMap(final Map<Variable, ClassNode> a, final Map<Variable, ClassNode> b) {
        return a.size() == b.size() && a.entrySet().stream().allMatch(e -> sameSharedType(e.getValue(), b.get(e.getKey())));
    }

    private boolean isErrorRecoveryExpression(final Expression exp) {
        if (errorRecoveryNodes.contains(exp)) return true;
        if (exp instanceof VariableExpression vexp) {
            Variable accessed = findTargetVariable(vexp);
            return accessed instanceof ASTNode node && errorRecoveryNodes.contains(node);
        }
        return false;
    }

    /**
     * Removes what a check of a member stored on its expressions, local variables and parameters, so
     * that a new check of it starts as the first did, see {@link #checkWithSharedVariableTypes}.
     */
    private static class CheckResultsRemover extends CodeVisitorSupport {
        private static final Object[] RESULTS = {INFERRED_TYPE, DECLARATION_INFERRED_TYPE, INFERRED_RETURN_TYPE, READONLY_PROPERTY,
            DIRECT_METHOD_CALL_TARGET, IMPLICIT_RECEIVER, PV_FIELDS_ACCESS, PV_FIELDS_MUTATION, DYNAMIC_RESOLUTION, SUPER_MOP_METHOD_REQUIRED,
            PARAMETER_TYPE, COMPOUND_ASSIGN_TARGET, ENCLOSING_INSTANCE_OF_RECEIVER, WILDCARD_WRITE_TARGET, WILDCARD_WRITE_KEY,
            StaticCompilationMetadataKeys.BINARY_EXP_TARGET, StaticCompilationMetadataKeys.PROPERTY_OWNER,
            StaticCompilationMetadataKeys.RECEIVER_OF_DYNAMIC_PROPERTY, StaticCompilationMetadataKeys.COMPONENT_TYPE,
            StaticCompilationMetadataKeys.EXTENSION_PROPERTY_GETTER};

        private final Set<Parameter> visitedParameters = Collections.newSetFromMap(new IdentityHashMap<>());

        private static void remove(final ASTNode node) {
            if (node instanceof MethodCallExpression call && call.getMethodTarget() != null
                    && call.getMethodTarget() == call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)) {
                call.setMethodTarget(null); // set by static compilation from the target the check selected
            }
            for (Object key : RESULTS) node.removeNodeMetaData(key);
        }

        private void remove(final Parameter[] parameters) {
            if (parameters != null) {
                for (Parameter parameter : parameters) {
                    if (parameter != null && visitedParameters.add(parameter)) {
                        parameter.removeNodeMetaData(INFERRED_TYPE);
                        if (parameter.hasInitialExpression()) parameter.getInitialExpression().visit(this);
                    }
                }
            }
        }

        @Override public void visitForLoop(final ForStatement s) { remove(new Parameter[]{s.getIndexVariable(), s.getValueVariable()}); super.visitForLoop(s); }
        @Override public void visitCatchStatement(final CatchStatement s) { remove(new Parameter[]{s.getVariable()}); super.visitCatchStatement(s); }
        @Override public void visitMethodCallExpression(final MethodCallExpression e) { remove(e); super.visitMethodCallExpression(e); }
        @Override public void visitStaticMethodCallExpression(final StaticMethodCallExpression e) { remove(e); super.visitStaticMethodCallExpression(e); }
        @Override public void visitConstructorCallExpression(final ConstructorCallExpression e) { remove(e); super.visitConstructorCallExpression(e); }
        @Override public void visitBinaryExpression(final BinaryExpression e) {
            while (e.getRightExpression() instanceof CastExpression cast && cast.getNodeMetaData(MAP_VALUE_CONVERSION) != null) {
                e.setRightExpression(cast.getExpression());
            }
            remove(e);
            super.visitBinaryExpression(e);
        }
        @Override public void visitTernaryExpression(final TernaryExpression e) { remove(e); super.visitTernaryExpression(e); }
        @Override public void visitShortTernaryExpression(final ElvisOperatorExpression e) { remove(e); super.visitShortTernaryExpression(e); }
        @Override public void visitPostfixExpression(final PostfixExpression e) { remove(e); super.visitPostfixExpression(e); }
        @Override public void visitPrefixExpression(final PrefixExpression e) { remove(e); super.visitPrefixExpression(e); }
        @Override public void visitBooleanExpression(final BooleanExpression e) { remove(e); super.visitBooleanExpression(e); }
        @Override public void visitNotExpression(final NotExpression e) { remove(e); super.visitNotExpression(e); }
        @Override public void visitClosureExpression(final ClosureExpression e) { remove(e); remove(e.getParameters()); super.visitClosureExpression(e); }
        @Override public void visitLambdaExpression(final LambdaExpression e) { remove(e); remove(e.getParameters()); super.visitLambdaExpression(e); }
        @Override public void visitTupleExpression(final TupleExpression e) { remove(e); super.visitTupleExpression(e); }
        @Override public void visitListExpression(final ListExpression e) { remove(e); super.visitListExpression(e); }
        @Override public void visitArrayExpression(final ArrayExpression e) { remove(e); super.visitArrayExpression(e); }
        @Override public void visitMapExpression(final MapExpression e) { remove(e); super.visitMapExpression(e); }
        @Override public void visitMapEntryExpression(final MapEntryExpression e) { remove(e); super.visitMapEntryExpression(e); }
        @Override public void visitRangeExpression(final RangeExpression e) { remove(e); super.visitRangeExpression(e); }
        @Override public void visitSpreadExpression(final SpreadExpression e) { remove(e); super.visitSpreadExpression(e); }
        @Override public void visitMethodPointerExpression(final MethodPointerExpression e) { remove(e); super.visitMethodPointerExpression(e); }
        @Override public void visitMethodReferenceExpression(final MethodReferenceExpression e) { remove(e); super.visitMethodReferenceExpression(e); }
        @Override public void visitUnaryMinusExpression(final UnaryMinusExpression e) { remove(e); super.visitUnaryMinusExpression(e); }
        @Override public void visitUnaryPlusExpression(final UnaryPlusExpression e) { remove(e); super.visitUnaryPlusExpression(e); }
        @Override public void visitBitwiseNegationExpression(final BitwiseNegationExpression e) { remove(e); super.visitBitwiseNegationExpression(e); }
        @Override public void visitCastExpression(final CastExpression e) { remove(e); super.visitCastExpression(e); }
        @Override public void visitVariableExpression(final VariableExpression e) {
            remove(e);
            if (e.getAccessedVariable() instanceof Parameter parameter) parameter.removeNodeMetaData(INFERRED_TYPE); // also an implicit "it"
            super.visitVariableExpression(e);
        }
        @Override public void visitDeclarationExpression(final DeclarationExpression e) { remove(e); super.visitDeclarationExpression(e); }
        @Override public void visitPropertyExpression(final PropertyExpression e) { remove(e); super.visitPropertyExpression(e); }
        @Override public void visitAttributeExpression(final AttributeExpression e) { remove(e); super.visitAttributeExpression(e); }
        @Override public void visitFieldExpression(final FieldExpression e) { remove(e); super.visitFieldExpression(e); }
        @Override public void visitSwitchExpression(final SwitchExpression e) { remove(e); super.visitSwitchExpression(e); }
    }

    /**
     * Reports a use that a closure or lambda makes of a closure shared variable it reads as the common
     * type of the types assigned to it, where that type has no method, property or constructor for the
     * use, or more than one; tells if it did.
     */
    private boolean addSharedVariableError(final ASTNode origin, final String member, final boolean ambiguous, final boolean receiverHasMember) {
        if (sharedVariableTypes.isEmpty() || typeCheckingContext.getEnclosingClosure() == null) return false;
        Expression receiver = null;
        List<Expression> arguments = List.of();
        if (origin instanceof MethodCallExpression call) {
            if (!call.isImplicitThis()) receiver = call.getObjectExpression();
            arguments = InvocationWriter.makeArgumentList(call.getArguments()).getExpressions();
        } else if (origin instanceof StaticMethodCallExpression || origin instanceof ConstructorCallExpression) {
            arguments = InvocationWriter.makeArgumentList(((MethodCall) origin).getArguments()).getExpressions();
        } else if (origin instanceof BinaryExpression binary) {
            int op = binary.getOperation().getType();
            boolean in = (op == KEYWORD_IN || op == COMPARE_NOT_IN); // "a in b" is "b.isCase(a)"
            receiver = in ? binary.getRightExpression() : binary.getLeftExpression();
            arguments = List.of(in ? binary.getLeftExpression() : binary.getRightExpression());
        } else if (origin instanceof PropertyExpression property) {
            receiver = property.getObjectExpression();
        } else if (origin instanceof PrefixExpression prefix) {
            receiver = prefix.getExpression();
        } else if (origin instanceof PostfixExpression postfix) {
            receiver = postfix.getExpression();
        } else if (origin instanceof UnaryMinusExpression minus) {
            receiver = minus.getExpression();
        } else if (origin instanceof UnaryPlusExpression plus) {
            receiver = plus.getExpression();
        } else if (origin instanceof BitwiseNegationExpression negation) {
            receiver = negation.getExpression();
        } else if (origin instanceof VariableExpression operand) { // "x++" and "++x" look up next() or previous() on x
            receiver = operand;
        }
        String problem;
        Expression variable;
        ClassNode type;
        Expression argument = arguments.stream().filter(a -> commonTypeOfSharedVariable(a) != null).findFirst().orElse(null);
        if ((type = commonTypeOfSharedVariable(receiver)) != null && (argument == null || !receiverHasMember)) {
            variable = receiver;
            problem = member + (ambiguous ? " is ambiguous for" : " does not exist in");
        } else { // the receiver has the method, but not for the argument
            if (argument == null) return false;
            variable = argument;
            type = commonTypeOfSharedVariable(variable);
            problem = member + (ambiguous ? " is ambiguous for" : " does not accept");
        }
        addStaticTypeError(String.format("The closure shared variable \"%s\" has been assigned with various types and %s the lowest upper bound of those types: %s",
                ((VariableExpression) variable).getName(), problem, prettyPrintTypeName(type)) + ". In general, this style of variable reuse is a bad practice because the compiler cannot determine safely what is the type of the variable at the moment of the call in a multi-threaded context.", origin);
        return true;
    }

    /**
     * Reports the errors and warnings of a check, an error as one error each, so that the compiler
     * stops once it has the number of errors its tolerance allows.
     */
    private static void reportCheckResults(final ErrorCollector collector, final ErrorCollector target) {
        if (collector.getWarnings() != null) collector.getWarnings().forEach(target::addWarning);
        if (collector.getErrors() != null) {
            for (Message error : collector.getErrors()) target.addError(error);
        }
    }

    // IdentityHashMap compares values by identity too, but a check can rebuild the same
    // parameterized type or intersection. ClassNode.equals alone loses both distinctions.
    private static boolean sameSharedType(final ClassNode a, final ClassNode b) {
        if (a == b) return true;
        if (b == null) return false;
        if (a.isArray() || b.isArray()) {
            return a.isArray() && b.isArray() && sameSharedType(a.getComponentType(), b.getComponentType());
        }
        if (a instanceof WideningCategories.LowestUpperBoundClassNode) {
            if (!(b instanceof WideningCategories.LowestUpperBoundClassNode)
                    || !sameSharedType(a.getUnresolvedSuperClass(), b.getUnresolvedSuperClass())) return false;
            ClassNode[] x = a.getInterfaces(), y = b.getInterfaces();
            if (x.length != y.length) return false;
            for (int i = 0; i < x.length; i += 1) {
                if (!sameSharedType(x[i], y[i])) return false;
            }
            return true;
        }
        if (a.isGenericsPlaceHolder() || b.isGenericsPlaceHolder()) {
            return a.isGenericsPlaceHolder() && b.isGenericsPlaceHolder()
                    && a.getUnresolvedName().equals(b.getUnresolvedName())
                    && !GenericsType.areDistinctTypeVariables(a, b);
        }
        if (a.redirect() != b.redirect()) return false;
        if (a.getOuterClassType() != b.getOuterClassType()
                && (a.getOuterClassType() == null || !sameSharedType(a.getOuterClassType(), b.getOuterClassType()))) return false;
        GenericsType[] x = a.getGenericsTypes(), y = b.getGenericsTypes();
        if (x == y) return true;
        if (x == null || y == null || x.length != y.length) return false;
        for (int i = 0; i < x.length; i += 1) {
            if (!sameSharedGenericsType(x[i], y[i])) return false;
        }
        return true;
    }

    private static boolean sameSharedGenericsType(final GenericsType a, final GenericsType b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.isPlaceholder() || b.isPlaceholder()) {
            return a.isPlaceholder() && b.isPlaceholder()
                    && a.getName().equals(b.getName())
                    && !GenericsType.areDistinctTypeVariables(a.getType(), b.getType());
        }
        if (a.isWildcard() != b.isWildcard()) return false;
        if (!a.isWildcard()) return sameSharedType(a.getType(), b.getType());
        ClassNode al = a.getLowerBound(), bl = b.getLowerBound();
        if ((al == null) != (bl == null)) return false;
        if (al != null) return sameSharedType(al, bl);
        boolean aUnbounded = isUnboundedWildcard(a), bUnbounded = isUnboundedWildcard(b);
        if (aUnbounded || bUnbounded) return aUnbounded && bUnbounded;
        ClassNode[] au = a.getUpperBounds(), bu = b.getUpperBounds();
        if (au == null || bu == null || au.length != bu.length) return false;
        for (int i = 0; i < au.length; i += 1) {
            if (!sameSharedType(au[i], bu[i])) return false;
        }
        return true;
    }

    // After a type error, error recovery defaults unresolved expressions to Object, which can
    // widen an already-tracked shared variable to Object on a subsequent pass without discovering
    // any real new assignment type.
    /**
     * Returns the common type of the types of the values assigned to a variable, or {@code null} if they
     * are one type. Types of one class whose type arguments differ give that class with wildcard type
     * arguments that preserve readable or writable bounds without allowing unsound writes: e.g.
     * {@code ArrayList<Sub1>} and {@code ArrayList<Sub2>} give {@code ArrayList<? extends Base>},
     * {@code List<String>} and {@code List<? super String>} give {@code List<? super String>}, and
     * mixing a parameterized type with a raw type gives unbounded wildcards {@code List<?>}.
     */
    private static ClassNode commonTypeOfAssignments(final List<ClassNode> types) {
        return commonTypeOfAssignments(types, Collections.emptyList());
    }

    private static ClassNode commonTypeOfAssignments(final List<ClassNode> types, final List<List<ClassNode>> visiting) {
        if (types.stream().allMatch(t -> t.isArray() && !isPrimitiveType(t.getComponentType()))) {
            List<ClassNode> components = new ArrayList<>(types.size());
            for (ClassNode type : types) {
                components.add(type.getComponentType());
            }
            ClassNode commonComponent = commonTypeOfAssignments(components, visiting);
            return commonComponent != null ? commonComponent.makeArray() : null;
        }
        if (types.stream().anyMatch(t -> t instanceof WideningCategories.LowestUpperBoundClassNode)) {
            return commonIntersectionType(types, visiting);
        }
        if (types.stream().distinct().count() > 1) {
            ClassNode lub = lowestUpperBound(types);
            boolean anyConcrete = types.stream().anyMatch(StaticTypeCheckingVisitor::hasConcreteTypeArguments);
            if (!anyConcrete && !lubHasGenericComponent(lub)) {
                return lub;
            }
            if (visiting.size() >= 8 || visiting.stream().anyMatch(prev -> sameSharedTypeSet(prev, types))) {
                return OBJECT_TYPE;
            }
            List<List<ClassNode>> nextVisiting = new ArrayList<>(visiting.size() + 1);
            nextVisiting.addAll(visiting);
            nextVisiting.add(types);
            ClassNode combined = parameterizeCommonSuperType(lub, types, nextVisiting);
            return anyConcrete ? wildcardRawType(combined) : combined;
        }
        ClassNode first = types.get(0);
        ClassNode commonOuter = null;
        boolean outerDiffer = false;
        ClassNode firstOuter = first.getOuterClassType();
        boolean anyOuter = false;
        boolean allOuter = true;
        for (ClassNode type : types) {
            if (type.getOuterClassType() != null) {
                anyOuter = true;
                if (firstOuter == null) firstOuter = type.getOuterClassType();
            } else {
                allOuter = false;
            }
        }
        if (anyOuter) {
            if (allOuter) {
                List<ClassNode> outerTypes = new ArrayList<>(types.size());
                for (ClassNode type : types) outerTypes.add(type.getOuterClassType());
                commonOuter = commonTypeOfAssignments(outerTypes, visiting);
                if (commonOuter != null) {
                    outerDiffer = true;
                } else {
                    commonOuter = firstOuter;
                }
            } else if (types.stream().anyMatch(t -> hasConcreteTypeArguments(t.getOuterClassType()))) {
                commonOuter = wildcardRawType(firstOuter.getPlainNodeReference());
                outerDiffer = true;
            }
        }
        GenericsType[] generics = first.getGenericsTypes();
        if (generics == null || generics.length == 0) {
            if (types.stream().anyMatch(StaticTypeCheckingVisitor::hasOwnConcreteTypeArguments)) {
                ClassNode raw = wildcardRawType(first);
                if (commonOuter != null) raw.setOuterClassType(commonOuter);
                return raw;
            }
            if (!outerDiffer) return null;
            ClassNode type = first.getPlainNodeReference();
            type.setOuterClassType(commonOuter);
            return type;
        }
        GenericsType[] common = new GenericsType[generics.length];
        boolean differ = false;
        for (int i = 0; i < generics.length; i += 1) {
            List<GenericsType> typeArguments = new ArrayList<>(types.size());
            for (ClassNode type : types) {
                GenericsType[] args = type.getGenericsTypes();
                if (args == null || args.length == 0) {
                    if (types.stream().anyMatch(StaticTypeCheckingVisitor::hasOwnConcreteTypeArguments)) {
                        ClassNode raw = wildcardRawType(first.getPlainNodeReference());
                        if (commonOuter != null) raw.setOuterClassType(commonOuter);
                        return raw;
                    }
                    if (!outerDiffer) return null;
                    ClassNode raw = first.getPlainNodeReference();
                    raw.setOuterClassType(commonOuter);
                    return raw;
                }
                if (args.length != generics.length || (args[i].isPlaceholder() && args[i].getName().startsWith("#"))) return null;
                typeArguments.add(args[i]);
            }
            GenericsType argument = commonTypeArgument(typeArguments, visiting);
            for (GenericsType original : typeArguments) {
                if (!sameSharedGenericsType(original, argument)) {
                    differ = true;
                    break;
                }
            }
            common[i] = argument;
        }
        if (!differ && !outerDiffer) return null;
        ClassNode type = first.getPlainNodeReference();
        type.setGenericsTypes(common);
        if (commonOuter != null) type.setOuterClassType(commonOuter);
        return type;
    }

    private static boolean lubHasGenericComponent(final ClassNode type) {
        if (type == null) return false;
        if (type instanceof WideningCategories.LowestUpperBoundClassNode) {
            if (lubHasGenericComponent(type.getUnresolvedSuperClass())) return true;
            for (ClassNode iface : type.getInterfaces()) {
                if (lubHasGenericComponent(iface)) return true;
            }
            return false;
        }
        GenericsType[] declared = type.redirect().getGenericsTypes();
        return declared != null && declared.length > 0;
    }

    private static boolean sameSharedTypeSet(final List<ClassNode> a, final List<ClassNode> b) {
        return a.stream().allMatch(x -> b.stream().anyMatch(y -> sameSharedType(x, y)))
                && b.stream().allMatch(y -> a.stream().anyMatch(x -> sameSharedType(x, y)));
    }

    private static ClassNode commonIntersectionType(final List<ClassNode> types, final List<List<ClassNode>> visiting) {
        List<ClassNode> superClasses = new ArrayList<>(types.size());
        ClassNode template = null;
        for (ClassNode type : types) {
            if (type instanceof WideningCategories.LowestUpperBoundClassNode) {
                if (template == null) template = type;
                superClasses.add(type.getUnresolvedSuperClass());
            } else {
                superClasses.add(type);
            }
        }
        ClassNode commonSuper = commonTypeOfAssignments(superClasses, visiting);
        if (commonSuper == null) commonSuper = superClasses.get(0);
        List<ClassNode> candidates = new ArrayList<>();
        Set<ClassNode> seenCandidates = new HashSet<>();
        for (ClassNode iface : template.getInterfaces()) {
            if (seenCandidates.add(iface.redirect())) candidates.add(iface);
            for (ClassNode superIface : iface.getAllInterfaces()) {
                if (seenCandidates.add(superIface.redirect())) candidates.add(superIface);
            }
        }
        for (ClassNode superIface : template.getUnresolvedSuperClass().getAllInterfaces()) {
            if (seenCandidates.add(superIface.redirect())) candidates.add(superIface);
        }
        List<ClassNode> commonInterfaces = new ArrayList<>();
        for (ClassNode iface : candidates) {
            ClassNode target = iface.redirect();
            if (implementsInterfaceOrIsSubclassOf(commonSuper, target)
                    || commonInterfaces.stream().anyMatch(existing -> implementsInterfaceOrIsSubclassOf(existing, target))) {
                continue;
            }
            List<ClassNode> slot = new ArrayList<>(types.size());
            boolean presentInAll = true;
            for (ClassNode type : types) {
                ClassNode match = null;
                if (type instanceof WideningCategories.LowestUpperBoundClassNode) {
                    for (ClassNode candidate : type.getInterfaces()) {
                        if (candidate.redirect() == target) {
                            match = candidate;
                            break;
                        }
                        if (match == null && implementsInterfaceOrIsSubclassOf(candidate, target)) {
                            match = projectOntoSuperType(candidate, target);
                        }
                    }
                    if (match == null && implementsInterfaceOrIsSubclassOf(type.getUnresolvedSuperClass(), target)) {
                        match = projectOntoSuperType(type.getUnresolvedSuperClass(), target);
                    }
                } else if (implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(type), target)) {
                    match = projectOntoSuperType(type, target);
                }
                if (match == null) {
                    presentInAll = false;
                    break;
                }
                slot.add(match);
            }
            if (presentInAll) {
                ClassNode commonIface = commonTypeOfAssignments(slot, visiting);
                commonInterfaces.add(commonIface != null ? commonIface : slot.get(0));
            }
        }
        ClassNode result = commonInterfaces.isEmpty()
                ? commonSuper
                : new WideningCategories.LowestUpperBoundClassNode(template.getUnresolvedName(), commonSuper, commonInterfaces.toArray(ClassNode.EMPTY_ARRAY));
        return types.stream().allMatch(t -> sameSharedType(t, result)) ? null : result;
    }

    private static ClassNode parameterizeCommonSuperType(final ClassNode superType, final List<ClassNode> types, final List<List<ClassNode>> visiting) {
        if (superType == null) return null;
        if (superType instanceof WideningCategories.LowestUpperBoundClassNode) {
            ClassNode superClass = parameterizeCommonSuperType(superType.getUnresolvedSuperClass(), types, visiting);
            ClassNode[] interfaces = superType.getInterfaces();
            ClassNode[] updated = null;
            for (int i = 0; i < interfaces.length; i += 1) {
                ClassNode next = parameterizeCommonSuperType(interfaces[i], types, visiting);
                if (next != interfaces[i]) {
                    if (updated == null) updated = interfaces.clone();
                    updated[i] = next;
                }
            }
            if (superClass == superType.getUnresolvedSuperClass() && updated == null) return superType;
            return new WideningCategories.LowestUpperBoundClassNode(superType.getUnresolvedName(), superClass, updated != null ? updated : interfaces);
        }
        GenericsType[] declared = superType.redirect().getGenericsTypes();
        if (declared == null || declared.length == 0) return superType;
        List<ClassNode> projected = new ArrayList<>(types.size());
        for (ClassNode type : types) {
            projected.add(projectOntoSuperType(type, superType));
        }
        ClassNode combined = commonTypeOfAssignments(projected, visiting);
        return combined != null ? combined : projected.get(0);
    }

    private static ClassNode projectOntoSuperType(final ClassNode sub, final ClassNode superType) {
        ClassNode target = superType.redirect();
        ClassNode wrapped = wrapTypeIfNecessary(sub);
        if (wrapped.redirect() == target) return wrapped;
        GenericsType[] declared = target.getGenericsTypes();
        if (declared == null || declared.length == 0) return target.getPlainNodeReference();
        if (!hasOwnConcreteTypeArguments(wrapped) && wrapped.redirect().getGenericsTypes() != null) {
            return target.getPlainNodeReference();
        }
        Map<GenericsTypeName, GenericsType> placeholders = extractPlaceHolders(wrapped, target);
        GenericsType[] projectedArgs = new GenericsType[declared.length];
        for (int i = 0; i < declared.length; i += 1) {
            GenericsType witness = placeholders.get(new GenericsTypeName(declared[i].getName()));
            if (witness == null) return target.getPlainNodeReference();
            projectedArgs[i] = witness;
        }
        ClassNode projected = target.getPlainNodeReference();
        projected.setGenericsTypes(projectedArgs);
        return projected;
    }

    private static GenericsType commonTypeArgument(final List<GenericsType> typeArguments, final List<List<ClassNode>> visiting) {
        boolean anyPlaceholder = false;
        boolean anyWildcard = false;
        boolean anyLowerBound = false;
        boolean anyUpperOnlyWildcard = false;
        for (GenericsType gt : typeArguments) {
            if (gt.isPlaceholder()) {
                anyPlaceholder = true;
            } else if (gt.isWildcard()) {
                anyWildcard = true;
                if (gt.getLowerBound() != null) {
                    anyLowerBound = true;
                } else {
                    anyUpperOnlyWildcard = true;
                }
            }
        }
        if (anyPlaceholder) {
            GenericsType first = typeArguments.get(0);
            if (first.isPlaceholder() && typeArguments.stream().allMatch(gt -> sameSharedGenericsType(first, gt))) {
                return first;
            }
        }
        if (anyLowerBound) {
            if (anyUpperOnlyWildcard) return sharedWildcard(OBJECT_TYPE);
            ClassNode lower = commonLowerBound(typeArguments);
            return lower != null ? lowerBoundedWildcard(lower) : sharedWildcard(OBJECT_TYPE);
        }
        List<ClassNode> upperBounds = new ArrayList<>(typeArguments.size());
        for (GenericsType gt : typeArguments) {
            upperBounds.add(readableBound(gt));
        }
        ClassNode common = commonTypeOfAssignments(upperBounds, visiting);
        if (common == null) {
            return (anyWildcard || anyPlaceholder) ? sharedWildcard(upperBounds.get(0)) : typeArguments.get(0);
        }
        if (!anyUpperOnlyWildcard && !anyPlaceholder && isObjectType(common)) {
            ClassNode lower = commonLowerBound(typeArguments);
            if (lower != null && !isObjectType(lower)) return lowerBoundedWildcard(lower);
        }
        return sharedWildcard(common);
    }

    private static ClassNode commonLowerBound(final List<GenericsType> typeArguments) {
        List<ClassNode> bounds = new ArrayList<>(typeArguments.size());
        for (GenericsType gt : typeArguments) {
            ClassNode bound = gt.isWildcard() ? gt.getLowerBound() : gt.getType();
            if (bound == null) return null;
            bounds.add(bound);
        }
        ClassNode best = null;
        for (ClassNode candidate : bounds) {
            boolean subtypeOfAll = true;
            for (ClassNode other : bounds) {
                if (!isSubtypeForLowerBound(candidate, other)) {
                    subtypeOfAll = false;
                    break;
                }
            }
            if (subtypeOfAll && (best == null || isSubtypeForLowerBound(best, candidate))) {
                best = candidate;
            }
        }
        return best;
    }

    private static GenericsType sharedWildcard(final ClassNode upperBound) {
        GenericsType wildcard = GenericsUtils.buildWildcardType(upperBound);
        wildcard.getType().putNodeMetaData(SHARED_VARIABLE_WILDCARD, Boolean.TRUE);
        return wildcard;
    }

    private static GenericsType lowerBoundedWildcard(final ClassNode lower) {
        GenericsType wildcard = new GenericsType(makeWithoutCaching("?"), null, lower);
        wildcard.getType().setRedirect(OBJECT_TYPE);
        wildcard.getType().putNodeMetaData(SHARED_VARIABLE_WILDCARD, Boolean.TRUE);
        wildcard.setWildcard(true);
        return wildcard;
    }

    private static ClassNode readableBound(final GenericsType gt) {
        if (gt.isWildcard()) {
            if (gt.getLowerBound() != null || isUnboundedWildcard(gt)) return OBJECT_TYPE;
            return getCombinedBoundType(gt);
        }
        if (gt.isPlaceholder()) {
            ClassNode[] upperBounds = gt.getUpperBounds();
            return upperBounds != null && upperBounds.length > 0 ? upperBounds[0] : OBJECT_TYPE;
        }
        return gt.getType();
    }

    private static boolean isSubtypeForLowerBound(final ClassNode sub, final ClassNode sup) {
        return isSubtypeForLowerBound(sub, sup, Collections.emptySet());
    }

    private static boolean isSubtypeForLowerBound(final ClassNode sub, final ClassNode sup, final Set<ClassNode> visiting) {
        if (sameSharedType(sub, sup)) return true;
        if (sub == null || sup == null) return false;
        if (sub.isGenericsPlaceHolder()) {
            if (visiting.contains(sub)) return false;
            Set<ClassNode> next = new HashSet<>(visiting);
            next.add(sub);
            GenericsType[] gts = sub.getGenericsTypes();
            ClassNode[] upperBounds = gts != null && gts.length > 0 ? gts[0].getUpperBounds() : null;
            if (upperBounds == null || upperBounds.length == 0) {
                return isSubtypeForLowerBound(OBJECT_TYPE, sup, next);
            }
            for (ClassNode bound : upperBounds) {
                if (isSubtypeForLowerBound(bound, sup, next)) return true;
            }
            return false;
        }
        if (sub.isArray() || sup.isArray()) {
            if (!sub.isArray() || !sup.isArray()) return isObjectType(sup) || implementsInterfaceOrIsSubclassOf(sub, sup);
            ClassNode subComp = sub.getComponentType(), supComp = sup.getComponentType();
            if (isPrimitiveType(subComp) || isPrimitiveType(supComp)) return subComp.equals(supComp);
            return isSubtypeForLowerBound(subComp, supComp, visiting);
        }
        if (sup.isGenericsPlaceHolder() || !implementsInterfaceOrIsSubclassOf(sub, sup)) return false;
        if (sup.getOuterClassType() != null) {
            ClassNode subOuter = sub.getOuterClassType();
            if (subOuter == null || !GenericsUtils.buildWildcardType(sup.getOuterClassType()).isCompatibleWith(subOuter)
                    || hasIncompatibleGenerics(sup.getOuterClassType(), subOuter)) {
                return false;
            }
        }
        GenericsType[] supArgs = sup.getGenericsTypes();
        if (supArgs != null && supArgs.length > 0) {
            ClassNode viewed = sub.equals(sup) ? sub : GenericsUtils.parameterizeType(sub, sup);
            GenericsType[] subArgs = viewed.getGenericsTypes();
            if (subArgs == null || subArgs.length != supArgs.length) return false;
            return GenericsUtils.buildWildcardType(sup).isCompatibleWith(viewed)
                    && !hasIncompatibleGenerics(sup, viewed);
        }
        return true;
    }

    private static boolean hasConcreteTypeArguments(ClassNode type) {
        while (type != null && type.isArray()) {
            type = type.getComponentType();
        }
        return hasOwnConcreteTypeArguments(type) || (type != null && hasConcreteTypeArguments(type.getOuterClassType()));
    }

    private static boolean hasOwnConcreteTypeArguments(ClassNode type) {
        while (type != null && type.isArray()) {
            type = type.getComponentType();
        }
        if (type == null || type == type.redirect()) return false;
        GenericsType[] gts = type.getGenericsTypes();
        if (gts == null || gts.length == 0) return false;
        for (GenericsType gt : gts) {
            if (!gt.isPlaceholder() || !gt.getName().startsWith("#")) return true;
        }
        return false;
    }

    private static ClassNode wildcardRawType(final ClassNode type) {
        if (type == null || type.isGenericsPlaceHolder()) return type;
        if (type.isArray()) {
            if (isPrimitiveType(type.getComponentType())) return type;
            ClassNode comp = wildcardRawType(type.getComponentType());
            return comp == type.getComponentType() ? type : comp.makeArray();
        }
        if (type instanceof WideningCategories.LowestUpperBoundClassNode) {
            ClassNode superClass = wildcardRawType(type.getUnresolvedSuperClass());
            ClassNode[] interfaces = type.getInterfaces();
            ClassNode[] updated = null;
            for (int i = 0; i < interfaces.length; i += 1) {
                ClassNode next = wildcardRawType(interfaces[i]);
                if (next != interfaces[i]) {
                    if (updated == null) updated = interfaces.clone();
                    updated[i] = next;
                }
            }
            if (superClass == type.getUnresolvedSuperClass() && updated == null) return type;
            return new WideningCategories.LowestUpperBoundClassNode(type.getUnresolvedName(), superClass, updated != null ? updated : interfaces);
        }
        ClassNode outer = type.getOuterClassType();
        ClassNode wildcardOuter = null;
        if (outer != null) {
            wildcardOuter = wildcardRawType(outer);
        } else if (type.getOuterClass() != null && !Modifier.isStatic(type.getModifiers())) {
            ClassNode candidate = wildcardRawType(type.getOuterClass().getPlainNodeReference());
            if (hasConcreteTypeArguments(candidate)) {
                wildcardOuter = candidate;
            }
        }
        boolean needsOwnWildcards = !hasOwnConcreteTypeArguments(type);
        GenericsType[] declared = needsOwnWildcards ? type.redirect().getGenericsTypes() : null;
        boolean hasDeclared = declared != null && declared.length > 0;
        if (!hasDeclared && wildcardOuter == outer) return type;
        ClassNode parameterized = type.getPlainNodeReference();
        if (hasDeclared) {
            GenericsType[] wildcards = new GenericsType[declared.length];
            for (int i = 0; i < declared.length; i += 1) {
                wildcards[i] = sharedWildcard(OBJECT_TYPE);
            }
            parameterized.setGenericsTypes(wildcards);
        } else {
            parameterized.setGenericsTypes(type.getGenericsTypes());
        }
        if (wildcardOuter != null) {
            parameterized.setOuterClassType(wildcardOuter);
        }
        return parameterized;
    }

    /**
     * Returns the common type a closure or lambda reads a closure shared variable as, if the expression
     * is one that it reads as that type, or else {@code null}.
     */
    private ClassNode commonTypeOfSharedVariable(final Expression expression) {
        if (expression instanceof VariableExpression variable && variable.isClosureSharedVariable()) {
            ClassNode type = sharedVariableTypes.get(findTargetVariable(variable));
            if (type != null && type.equals(getType(variable))) return type;
        }
        return null;
    }

    /**
     * Restores variable-expression metadata saved before a closure visit.
     */
    protected void restoreVariableExpressionMetadata(final Map<VariableExpression, Map<StaticTypesMarker, Object>> typesBeforeVisit) {
        if (typesBeforeVisit != null) {
            typesBeforeVisit.forEach((var, map) -> {
                for (StaticTypesMarker marker : StaticTypesMarker.values()) {
                    // GROOVY-9344, GROOVY-9516: keep type
                    if (marker == INFERRED_TYPE) continue;

                    Object value = map.get(marker);
                    if (value == null) {
                        var.removeNodeMetaData(marker);
                    } else {
                        var.putNodeMetaData(marker, value);
                    }
                }
                var.removeNodeMetaData(DECLARATION_INFERRED_TYPE); // GROOVY-8946
            });
        }
    }

    /**
     * Saves variable-expression metadata that must survive closure re-visits.
     */
    protected void saveVariableExpressionMetadata(final Set<VariableExpression> closureSharedExpressions, final Map<VariableExpression, Map<StaticTypesMarker, Object>> typesBeforeVisit) {
        for (VariableExpression ve : closureSharedExpressions) {
            Variable v;
            while ((v = ve.getAccessedVariable()) != ve && v instanceof VariableExpression) {
                ve = (VariableExpression) v;
            }

            Map<StaticTypesMarker, Object> metadata = new EnumMap<>(StaticTypesMarker.class);
            for (StaticTypesMarker marker : StaticTypesMarker.values()) {
                Object value = ve.getNodeMetaData(marker);
                if (value != null) {
                    metadata.put(marker, value);
                }
            }
            typesBeforeVisit.put(ve, metadata);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitConstructor(final ConstructorNode node) {
        if (shouldSkipMethodNode(node)) {
            return;
        }
        prepareFinalFieldFlow(node.getDeclaringClass());
        super.visitConstructor(node);
    }

    /** {@inheritDoc} */
    @Override
    public void visitMethod(final MethodNode node) {
        if (shouldSkipMethodNode(node)) {
            return;
        }
        if (node.isStaticConstructor()) {
            // visited once, ahead of the field initializers; see pullStaticInitializer
            if (Boolean.TRUE.equals(node.putNodeMetaData(STATIC_INIT_VISITED, Boolean.TRUE))) return;
        } else {
            prepareFinalFieldFlow(node.getDeclaringClass());
        }
        // GROOVY-12901: the extensions of the method receive its before and after events, too
        doWithTypeCheckingExtensions(node, method -> {
            if (!extension.beforeVisitMethod(method)) {
                ErrorCollector collector = method.getNodeMetaData(ERROR_COLLECTOR);
                if (collector != null) {
                    typeCheckingContext.getErrorCollector().addCollectorContents(collector);
                } else {
                    startMethodInference(method, typeCheckingContext.getErrorCollector());
                }
                method.removeNodeMetaData(ERROR_COLLECTOR);
            }
            extension.afterVisitMethod(method);
        });
    }

    /**
     * Starts type inference for the supplied method using the supplied error collector.
     */
    protected void startMethodInference(final MethodNode node, final ErrorCollector collector) {
        // second, we must ensure that this method MUST be statically checked
        // for example, in a mixed mode where only some methods are statically checked
        // we must not visit a method which used dynamic dispatch.
        // We do not check for an annotation because some other AST transformations
        // may use this visitor without the annotation being explicitly set
        if ((typeCheckingContext.methodsToBeVisited.isEmpty() || typeCheckingContext.methodsToBeVisited.contains(node))
                && typeCheckingContext.alreadyVisitedMethods.add(node)) { // prevent re-visiting method (infinite loop)
            typeCheckingContext.pushErrorCollector(collector);
            boolean osc = typeCheckingContext.isInStaticContext;
            boolean inferReturnType = isReturnTypeInferenceCandidate(node);
            if (inferReturnType) { // GROOVY-12472: a call within the body sees the declared type
                node.removeNodeMetaData(BODY_RETURN_TYPE);
                node.putNodeMetaData(RETURN_TYPES, new ArrayList<ClassNode>());
            }
            try {
                // GROOVY-7890: non-static trait method is static in helper type
                typeCheckingContext.isInStaticContext = isNonStaticHelperMethod(node) ? false : node.isStatic();

                super.visitMethod(node);
            } finally {
                typeCheckingContext.isInStaticContext = osc;
            }
            if (inferReturnType) {
                publishInferredReturnType(node);
            }
            typeCheckingContext.popErrorCollector();
            node.putNodeMetaData(ERROR_COLLECTOR, collector);
        }
    }

    /** {@inheritDoc} */
    @Override
    protected void visitConstructorOrMethod(final MethodNode node, final boolean isConstructor) {
        SharedVariableExpressionRewriter.rewrite(node);
        typeCheckingContext.pushEnclosingMethod(node);
        Set<Expression> oldGuards = pushInstanceOfGuards();
        // GROOVY-12166: statement-level instanceof narrowing (return, assert)
        // records into the enclosing temporary-type-info frame; scope it to
        // this member so narrowing keyed by a shared node (e.g. a FieldNode)
        // cannot leak into members visited later
        typeCheckingContext.pushTemporaryTypeInfo();
        final ClassNode returnType = node.getReturnType(); // GROOVY-10660: implicit return case
        if (!isConstructor && !node.isVoidMethod() && !node.isDynamicReturnType() && !isObjectType(returnType)) { // GROOVY-12727: not only functional types
            new ReturnAdder(returnStmt -> applyTargetType(returnType, returnStmt.getExpression())).visitMethod(node);
        }
        readClosureParameterAnnotation(node); // GROOVY-6603
        ClassTagSupport.validateParameters(this, node); // GROOVY-12115
        doWithTypeCheckingExtensions(node, it -> checkWithSharedVariableTypes(it, it.getCode(), () -> super.visitConstructorOrMethod(it, isConstructor)));
        if (node.hasDefaultValue()) {
            visitDefaultParameterArguments(node.getParameters());
        }
        if (!isConstructor) {
            returnAdder.visitMethod(node); // GROOVY-7753: we cannot count these auto-generated return statements, see `typeCheckingContext.pushEnclosingReturnStatement`
        } else if (!((ConstructorNode) node).firstStatementIsSpecialConstructorCall()) {
            ClassNode superClass = node.getDeclaringClass().getSuperClass(); // GROOVY-11274: check implicit "super()"
            boolean isInnerClass = superClass.getOuterClass() != null && !Modifier.isStatic(superClass.getModifiers());
            Expression superCall = ctorSuperX(args(isInnerClass ? List.of(castX(superClass.getOuterClass(), nullX())) : List.of()));
            if (node.getCode() != null) superCall.setSourcePosition(node.getCode());
            superCall.visit(this);
        }
        typeCheckingContext.popTemporaryTypeInfo();
        instanceOfGuards = oldGuards;
        typeCheckingContext.popEnclosingMethod();
    }

    private void readClosureParameterAnnotation(final MethodNode node) {
        for (Parameter parameter : node.getParameters()) {
            for (AnnotationNode annotation : parameter.getAnnotations()) {
                if (annotation.getClassNode().equals(CLOSUREPARAMS_CLASSNODE)) {
                    // GROOVY-6603: propagate closure parameter types
                    Expression value = annotation.getMember("value");
                    Expression options = annotation.getMember("options");
                    List<ClassNode[]> signatures = getSignaturesFromHint(node, value, options, annotation);
                    if (signatures.size() == 1) { // TODO: handle multiple signatures
                        parameter.putNodeMetaData(CLOSURE_ARGUMENTS, Arrays.stream(signatures.get(0)).map(t -> new Parameter(t,"")).toArray(Parameter[]::new));
                    }
                }
            }
        }
    }

    private void visitDefaultParameterArguments(final Parameter[] parameters) {
        for (Parameter parameter : parameters) {
            if (!parameter.hasInitialExpression()) continue;
            // GROOVY-10094: visit param default argument expression
            checkWithSharedVariableTypes(null, parameter.getInitialExpression(),
                    () -> visitInitialExpression(parameter.getInitialExpression(), varX(parameter), parameter));
            // GROOVY-10104: remove direct target setting to prevent errors
            parameter.getInitialExpression().visit(new CodeVisitorSupport() {
                @Override
                public void visitMethodCallExpression(final MethodCallExpression mce) {
                    super.visitMethodCallExpression(mce);
                    mce.setMethodTarget(null);
                }
            });
        }
    }

    /** {@inheritDoc} */
    @Override
    protected void visitObjectInitializerStatements(final ClassNode node) {
        // visited once, ahead of the constructor bodies and methods; see prepareFinalFieldFlow
        if (Boolean.TRUE.equals(node.redirect().putNodeMetaData(OBJECT_INIT_DONE, Boolean.TRUE))) return;
        // GROOVY-5450: create fake constructor node so final field analysis can allow write within non-static initializer block(s)
        ConstructorNode init = new ConstructorNode(0, null, null, new BlockStatement(node.getObjectInitializerStatements(), null));
        init.setDeclaringClass(node); // GROOVY-12761: so SC sees the class of the initializer blocks
        typeCheckingContext.pushEnclosingMethod(init);
        typeCheckingContext.pushTemporaryTypeInfo(); // GROOVY-12166: member scope
        Set<Expression> oldGuards = pushInstanceOfGuards();
        checkWithSharedVariableTypes(null, init.getCode(), () -> super.visitObjectInitializerStatements(node));
        instanceOfGuards = oldGuards;
        typeCheckingContext.popTemporaryTypeInfo();
        typeCheckingContext.popEnclosingMethod();
    }

    /**
     * Adds {@link TypeChecked.TypeCheckingInfo} metadata for an inferred method return type.
     */
    protected void addTypeCheckingInfoAnnotation(final MethodNode node) {
        addTypeCheckingInfoAnnotation(node, CURRENT_SIGNATURE_PROTOCOL_VERSION, getTransformLoader());
    }

    private void addTypeCheckingInfoAnnotation(final MethodNode node, final ClassNode rtype) {
        addTypeCheckingInfoAnnotation(node, rtype, SignatureCodecFactory.getCodec(CURRENT_SIGNATURE_PROTOCOL_VERSION, getTransformLoader()));
    }

    /**
     * Writes {@code TypeCheckingInfo} using protocol {@code version}. A version
     * this compiler does not implement leaves {@code node} unchanged and does
     * not call {@link SignatureCodec#encode}.
     */
    void addTypeCheckingInfoAnnotation(final MethodNode node, final int version, final ClassLoader loader) {
        addTypeCheckingInfoAnnotation(node, SignatureCodecFactory.getCodec(version, loader));
    }

    /**
     * Writes {@code TypeCheckingInfo} with the supplied codec. A {@code null}
     * codec, or an {@code encode} result of {@code null}, leaves {@code node}
     * unchanged.
     */
    void addTypeCheckingInfoAnnotation(final MethodNode node, final SignatureCodec codec) {
        addTypeCheckingInfoAnnotation(node, getInferredReturnType(node), codec);
    }

    private void addTypeCheckingInfoAnnotation(final MethodNode node, final ClassNode rtype, final SignatureCodec codec) {
        // TypeChecked$TypeCheckingInfo cannot be applied on constructors
        if (node.isConstructor()) return;

        // if a returned inferred type is available and no @TypeCheckingInfo is on node, then add an
        // annotation to the method node
        if (rtype != null && node.getAnnotations(TYPECHECKING_INFO_NODE).isEmpty()) {
            if (codec == null) return;
            String genericsSignature = codec.encode(rtype);
            if (genericsSignature != null) {
                AnnotationNode anno = new AnnotationNode(TYPECHECKING_INFO_NODE);
                anno.setMember("version", CURRENT_SIGNATURE_PROTOCOL);
                ConstantExpression signature = new ConstantExpression(genericsSignature);
                signature.setType(STRING_TYPE);
                anno.setMember("inferredType", signature);
                node.addAnnotation(anno);
            }
        }
    }

    //--------------------------------------------------------------------------
    // GROOVY-12472: inferred return types of methods with a sole implementation

    /**
     * Indicates whether the return type of {@code node} is inferred from its body:
     * it is declared {@code def} and, at least for statically dispatched calls, no
     * other body can run for a call that resolves to it.
     */
    private static boolean isReturnTypeInferenceCandidate(final MethodNode node) {
        return node.isDynamicReturnType() && hasSoleImplementation(node, true);
    }

    /**
     * Indicates whether a call that resolves to {@code method} can only run the body
     * of {@code method}. A final method, or a method of a final class, has no other
     * body. A private or static method has none only for a statically dispatched
     * call: a dynamic call can select a same-named method of a subclass. Any other
     * method, including a package-private or protected one, can be overridden, so
     * it has no sole implementation even under static compilation.
     */
    private static boolean hasSoleImplementation(final MethodNode method, final boolean staticDispatch) {
        if (method instanceof ConstructorNode || method instanceof ExtensionMethodNode
                || method.isAbstract() || method.isSynthetic()) {
            return false;
        }
        ClassNode type = method.getDeclaringClass();
        if (type == null || type.isInterface()
                || (type.getOuterClass() != null && Traits.isTrait(type.getOuterClass()))) { // trait helper
            return false;
        }
        if (method.isFinal() || Modifier.isFinal(type.getModifiers())) {
            return true;
        }
        return staticDispatch && (method.isPrivate() || method.isStatic());
    }

    /**
     * Indicates whether calls at the current position are dispatched statically,
     * as they are in statically compiled code.
     *
     * @since 7.0.0
     */
    protected boolean isStaticDispatchScope() {
        return false;
    }

    /**
     * Records the type of a value returned by {@code method}, if the return type
     * of {@code method} is being inferred.
     */
    private void recordMethodReturnType(final MethodNode method, final ReturnStatement statement) {
        List<ClassNode> types = method.getNodeMetaData(RETURN_TYPES);
        if (types == null || statement.isReturningNullOrVoid()) return; // null fits any reference type
        Expression expression = statement.getExpression();
        ClassNode type = getType(expression);
        if (type == null || referencesClosureSharedVariable(expression)) {
            type = OBJECT_TYPE; // not settled until the second pass
        } else if (isPrimitiveVoid(type)) {
            return; // the method returns null
        }
        types.add(wrapTypeIfNecessary(type));
    }

    private static boolean referencesClosureSharedVariable(final Expression expression) {
        boolean[] found = new boolean[1];
        expression.visit(new CodeVisitorSupport() {
            @Override
            public void visitVariableExpression(final VariableExpression ve) {
                if (ve.isClosureSharedVariable() || (ve.getAccessedVariable() instanceof VariableExpression av && av.isClosureSharedVariable())) {
                    found[0] = true;
                }
            }
            @Override
            public void visitClosureExpression(final ClosureExpression ce) {
                // the closure is the value; its body is not evaluated here
            }
        });
        return found[0];
    }

    /**
     * Stores the least upper bound of the types returned by {@code node} as its
     * inferred return type and, unless {@code node} is private, records it on the
     * class file for callers compiled later.
     */
    private void publishInferredReturnType(final MethodNode node) {
        List<ClassNode> types = node.getNodeMetaData(RETURN_TYPES);
        node.removeNodeMetaData(RETURN_TYPES);
        if (types == null) return; // nothing was recorded for this method
        ClassNode inferred = null;
        for (ClassNode type : types) {
            inferred = (inferred == null ? type : lowestUpperBound(inferred, type));
        }
        if (inferred != null && isSpecificNamedType(inferred)) {
            node.putNodeMetaData(BODY_RETURN_TYPE, inferred);
            if (!node.isPrivate()) {
                addTypeCheckingInfoAnnotation(node, inferred);
            }
        }
    }

    /**
     * Indicates whether {@code type} is more specific than {@code Object} and has a
     * binary name: not a union, a lowest upper bound or a type parameter.
     */
    private static boolean isSpecificNamedType(final ClassNode type) {
        return !isObjectType(type)
                && !(type instanceof UnionTypeClassNode)
                && !(type instanceof WideningCategories.LowestUpperBoundClassNode)
                && !type.isGenericsPlaceHolder()
                && !GenericsUtils.hasUnresolvedGenerics(type);
    }

    /**
     * Returns the type of a call to {@code target}: its inferred return type when
     * only its body can run for the call and that type is known here, otherwise
     * its declared return type. A call that names the class of a static method,
     * explicitly or from a static context, runs that method under any dispatch.
     * <p>
     * A precompiled method contributes the type recorded on its class file. A
     * method of the class being checked is visited first, if necessary; one of
     * another class of the compilation unit contributes nothing, since whether it
     * has been checked yet depends on the order in which classes are checked.
     */
    private ClassNode getCallReturnType(final MethodNode target, final boolean classReceiver) {
        ClassNode inferred = null;
        if (hasSoleImplementation(target, isStaticDispatchScope() || (classReceiver && target.isStatic()))) {
            if (!target.getDeclaringClass().isPrimaryClassNode()) {
                inferred = readInferredReturnType(target);
            } else if (target.isDynamicReturnType() && canInferReturnTypeOnDemand(target)) {
                inferReturnTypeOnDemand(target);
                inferred = target.getNodeMetaData(BODY_RETURN_TYPE);
            }
        }
        return inferred != null ? inferred : getType(target);
    }

    /**
     * Indicates whether {@code target} can be checked ahead of its turn: it belongs
     * to the class being checked, is not skipped, and no type-checking extension
     * expects to see its visit at its declaration.
     */
    private boolean canInferReturnTypeOnDemand(final MethodNode target) {
        ClassNode enclosing = typeCheckingContext.getEnclosingClassNode();
        if (enclosing == null || enclosing.redirect() != target.getDeclaringClass().redirect() || isSkipMode(target)) {
            return false;
        }
        for (ClassNode type : getTypeCheckingAnnotations()) {
            for (AnnotationNode anno : target.getAnnotations(type)) {
                if (anno.getMember("extensions") != null) return false;
            }
        }
        return extension.handlers.stream().allMatch(h -> h instanceof EnumTypeCheckingExtension || h instanceof TraitTypeCheckingExtension);
    }

    /**
     * Checks {@code target} now, if it has not been visited yet, as if from its
     * declaration. Its errors are reported when its turn comes.
     */
    private void inferReturnTypeOnDemand(final MethodNode target) {
        if (typeCheckingContext.alreadyVisitedMethods.contains(target)) return; // visited, or being visited
        Runnable restore = typeCheckingContext.detachFromEnclosingScope();
        FieldNode field = currentField;
        PropertyNode property = currentProperty;
        currentField = null;
        currentProperty = null;
        try {
            silentlyVisitMethodNode(target);
        } finally {
            currentField = field;
            currentProperty = property;
            restore.run();
        }
    }

    /**
     * Returns the inferred return type recorded on the class file of a precompiled
     * method, or {@code null} if there is none this compiler can use.
     */
    private ClassNode readInferredReturnType(final MethodNode target) {
        return precompiledReturnTypes.computeIfAbsent(target, this::decodeInferredReturnType).orElse(null);
    }

    private Optional<ClassNode> decodeInferredReturnType(final MethodNode method) {
        List<AnnotationNode> infos = method.getAnnotations(TYPECHECKING_INFO_NODE);
        if (infos.isEmpty() || !isObjectType(method.getReturnType())) { // a declared return type is the contract
            return Optional.empty();
        }
        AnnotationNode info = infos.get(0);
        if (info.getMember("version") instanceof ConstantExpression v && v.getValue() instanceof Integer version
                && info.getMember("inferredType") instanceof ConstantExpression s && s.getValue() instanceof String signature) {
            SignatureCodec codec = SignatureCodecFactory.getCodec(version, getSourceUnit().getClassLoader());
            if (codec != null) { // GROOVY-12445: payload of an unknown version is not read
                try {
                    ClassNode type = codec.decode(signature);
                    if (type != null && isSpecificNamedType(type) && isLoaded(type)) {
                        return Optional.of(type);
                    }
                } catch (RuntimeException ignore) {
                    // unreadable payload: use the declared return type
                }
            }
        }
        return Optional.empty();
    }

    /** Indicates whether every class named by a decoded type was found on the classpath. */
    private static boolean isLoaded(final ClassNode type) {
        if (type.isArray()) return isLoaded(type.getComponentType());
        if (!type.isResolved()) return false;
        GenericsType[] generics = type.getGenericsTypes();
        if (generics != null) {
            for (GenericsType gt : generics) {
                if (!isLoaded(gt.getType())) return false;
                if (gt.getLowerBound() != null && !isLoaded(gt.getLowerBound())) return false;
                if (gt.getUpperBounds() != null) {
                    for (ClassNode bound : gt.getUpperBounds()) {
                        if (!isLoaded(bound)) return false;
                    }
                }
            }
        }
        return true;
    }

    /** {@inheritDoc} */
    @Override
    public void visitStaticMethodCallExpression(final StaticMethodCallExpression call) {
        String name = call.getMethod();
        if (name == null) {
            addStaticTypeError("cannot resolve dynamic method name at compile time.", call);
            return;
        }
        ClassNode type = call.getOwnerType();
        if (type.isEnum() && name.equals("$INIT")) { // GROOVY-10845: $INIT(Object[]) delegates to constructor
            Expression target = typeCheckingContext.getEnclosingBinaryExpression().getLeftExpression();
            ConstructorCallExpression cce = new ConstructorCallExpression(type, call.getArguments());
            cce.setSourcePosition(((FieldExpression) target).getField());
            visitConstructorCallExpression(cce);

            MethodNode init = type.getDeclaredMethods("$INIT").get(0);
            call.putNodeMetaData(INFERRED_TYPE, init.getReturnType());
            call.putNodeMetaData(DIRECT_METHOD_CALL_TARGET, init);
            return;
        }
        if (extension.beforeMethodCall(call)) {
            extension.afterMethodCall(call);
            return;
        }
        typeCheckingContext.pushEnclosingMethodCall(call);
        try {
            ArgumentListExpression argumentList = InvocationWriter.makeArgumentList(call.getArguments());

            boolean functorsVisited = false; // visit *after* method selection
            visitMethodCallArguments(type, argumentList, functorsVisited, null);

            {
                ClassNode[] args = getArgumentTypes(argumentList);
                List<MethodNode> opts = findMethod(type, name, args);
                if (opts.isEmpty()) {
                    opts = extension.handleMissingMethod(type, name, argumentList, args, call);
                }
                if (opts.isEmpty()) {
                    addNoMatchingMethodError(type, name, args, call);
                } else {
                    opts = disambiguateMethods(opts, type, args, call);
                    if (opts.size() != 1) {
                        addAmbiguousErrorMessage(opts, name, args, call);
                    } else {
                        MethodNode targetMethod = opts.get(0);
                        storeTargetMethod(call, targetMethod); // trigger onMethodSelection
                        if (call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET) == targetMethod) {
                            // GROOVY-8909, GROOVY-8961, GROOVY-9734, GROOVY-9844, GROOVY-9915, et al.
                            resolvePlaceholdersFromImplicitTypeHints(args, argumentList, targetMethod.getParameters());
                            typeCheckMethodsWithGenericsOrFail(type, args, targetMethod, call);

                            ClassNode returnType = getCallReturnType(targetMethod, true);
                            if (isUsingGenericsOrIsArrayUsingGenerics(returnType)) {
                                functorsVisited = true; // visit functional argument(s) with selected method
                                visitMethodCallArguments(type, argumentList, functorsVisited, targetMethod);
                                ClassNode rt = inferReturnTypeGenerics(type, targetMethod, argumentList);
                                if (rt != null && implementsInterfaceOrIsSubclassOf(rt, returnType)) {
                                    returnType = rt;
                                }
                            }
                            ClassNode forAwaitType = forAwaitIterableType(targetMethod, args);
                            if (forAwaitType != null) {
                                returnType = forAwaitType;
                            }
                            storeType(call, returnType);
                        }
                    }
                }
            }

            // type-checking extension may have changed or cleared target method
            MethodNode target = call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
            if (!functorsVisited) {
                visitMethodCallArguments(type, argumentList, true, target);
            }
            if (target != null) { Parameter[] params = target.getParameters();
                checkClosureMetadata(argumentList.getExpressions(), params);
                checkForbiddenSpreadArgument(argumentList, params);
            } else {
                checkForbiddenSpreadArgument(argumentList);
            }
        } finally {
            try {
                extension.afterMethodCall(call);
            } finally {
                typeCheckingContext.popEnclosingMethodCall();
            }
        }
    }

    /**
     * @deprecated this method is unused, replaced with {@link DelegatesTo} inference.
     */
    @Deprecated(forRemoval = true, since = "2.5.0")
    protected void checkClosureParameters(final Expression callArguments, final ClassNode receiver) {
        if (callArguments instanceof ArgumentListExpression argList) {
            ClosureExpression closure = (ClosureExpression) argList.getExpression(0);
            Parameter[] parameters = closure.getParameters();
            if (parameters.length > 1) {
                addStaticTypeError("Unexpected number of parameters for a with call", argList);
            } else if (parameters.length == 1) {
                Parameter param = parameters[0];
                if (!param.isDynamicTyped() && !isAssignableTo(receiver, param.getType().redirect())) {
                    addStaticTypeError("Expected parameter type: " + prettyPrintType(receiver) + " but was: " + prettyPrintType(param.getType()), param);
                }
            }
            closure.putNodeMetaData(DELEGATION_METADATA, newDelegationMetadata(receiver, Closure.DELEGATE_FIRST));
        }
    }

    /**
     * Visits a method call target, to infer the type. Don't report errors right
     * away, that will be done by a later visitMethod call.
     */
    protected void silentlyVisitMethodNode(final MethodNode directMethodCallCandidate) {
        // visit is authorized because the classnode belongs to the same source unit
        ErrorCollector collector = new ErrorCollector(typeCheckingContext.getErrorCollector().getConfiguration());
        startMethodInference(directMethodCallCandidate, collector);
    }

    /**
     * Visits method-call arguments and defers functional arguments until a target is known.
     */
    protected void visitMethodCallArguments(final ClassNode receiver, final ArgumentListExpression arguments, final boolean visitFunctors, final MethodNode selectedMethod) {
        Parameter[] parameters;
        List<Expression> expressions = new ArrayList<>();
        if (selectedMethod instanceof ExtensionMethodNode) {
            parameters = ((ExtensionMethodNode) selectedMethod).getExtensionMethodNode().getParameters();
            expressions.add(varX("$self", receiver));
        } else {
            parameters = selectedMethod != null ? selectedMethod.getParameters() : Parameter.EMPTY_ARRAY;
        }
        expressions.addAll(arguments.getExpressions());

        int nExpressions = expressions.size();
        int nthParameter = parameters.length - 1;
        int nSelf = nExpressions - arguments.getExpressions().size(); // receiver of an extension method
        for (int i = 0; i < nExpressions; i += 1) {
            Expression expression = expressions.get(i);
            if (visitFunctors == (expression instanceof ClosureExpression || expression instanceof MethodPointerExpression)) {
                if (visitFunctors && nthParameter != -1) { // GROOVY-10636: vargs call
                    Parameter declared = parameters[Math.min(i, nthParameter)], target = declared;
                    ClassNode targetType = target.getType();
                    if (targetType.isArray() && i >= nthParameter)
                        targetType = targetType.getComponentType();
                    ClassNode functionalType = (i < nSelf || !isFunctionalLiteral(expression) ? null
                            : getFunctionalTypeArgument(receiver, selectedMethod, arguments, i - nSelf, targetType));
                    if (functionalType != null) { // a type parameter the call binds to a functional interface
                        targetType = functionalType;
                        if (declared.getAnnotations(CLOSUREPARAMS_CLASSNODE).isEmpty())
                            target = new Parameter(functionalType, declared.getName());
                    }
                    boolean coerceToMethod = isSAMType(targetType);
                    if (coerceToMethod) { // resolve the target parameter's type
                        Map<GenericsTypeName, GenericsType> context = extractPlaceHoldersVisibleToDeclaration(receiver, selectedMethod, arguments);
                        targetType = applyGenericsContext(context, targetType);
                        expression.putNodeMetaData(PARAMETER_TYPE, targetType);
                    }
                    if (expression instanceof ClosureExpression) {
                        checkClosureWithDelegatesTo(receiver, selectedMethod, args(expressions), parameters, expression, declared);
                        if (i > 0 || !(selectedMethod instanceof ExtensionMethodNode)) {
                            inferClosureParameterTypes(receiver, arguments, (ClosureExpression) expression, target, selectedMethod);
                        }
                        if (coerceToMethod && targetType.isInterface()) { // @FunctionalInterface
                            storeInferredReturnType(expression, GenericsUtils.parameterizeSAM(targetType).getV2());
                        } else if (isClosureWithType(targetType)) {
                            storeInferredReturnType(expression, getCombinedBoundType(targetType.getGenericsTypes()[0]));
                        }
                    } else if (expression instanceof MethodReferenceExpression) {
                        if (coerceToMethod && targetType.isInterface()) { // @FunctionalInterface
                            LambdaExpression lambda = constructLambdaExpressionForMethodReference(
                                                        targetType, (MethodReferenceExpression) expression);
                            inferClosureParameterTypes(receiver, arguments, lambda, target, selectedMethod);
                            expression.putNodeMetaData(PARAMETER_TYPE, lambda.getNodeMetaData(PARAMETER_TYPE));
                            expression.putNodeMetaData(CLOSURE_ARGUMENTS, lambda.getNodeMetaData(CLOSURE_ARGUMENTS));
                        } else {
                            addStaticTypeError("Argument is a method reference, but parameter type '" + prettyPrintTypeName(targetType) + "' is not a functional interface", expression);
                        }
                    }
                }
                expression.visit(this);
                expression.removeNodeMetaData(DELEGATION_METADATA);
            }
            if (i == 0 && parameters.length > 0 && expression instanceof MapExpression) {
                checkNamedParamsAnnotation(parameters[0], (MapExpression) expression, isNestedCopyWith(selectedMethod));
            }
        }
    }

    /**
     * Tells if the expression is a lambda or method reference written where the type checker resolves the
     * functional interface of a parameter declared with a type parameter: only in statically compiled code, and
     * for a lambda only with {@link CompilerConfiguration#LAMBDA_TYPE_ARGUMENT} set, since a lambda for such a
     * parameter is otherwise compiled as a closure. Dynamic and type-checked calls pass such an argument as they are.
     */
    private boolean isFunctionalLiteral(final Expression expression) {
        if (expression instanceof LambdaExpression) {
            return isStaticDispatchScope() && SystemUtil.getBooleanSafe(CompilerConfiguration.LAMBDA_TYPE_ARGUMENT);
        }
        return expression instanceof MethodReferenceExpression && isStaticDispatchScope();
    }

    /**
     * Returns the functional interface a call binds a parameter declared with a type parameter to, such as
     * {@code Supplier<String>} for the parameter of {@code add(E)} called on a {@code List<Supplier<String>>},
     * or for the second {@code T} of {@code <T extends Function<String, String>> m(T a, T b)} called with a
     * subinterface of {@code Function} as the first argument. A lambda or method reference for the parameter
     * is compiled for that interface. Neither the argument itself nor any closure, lambda or method reference
     * passed for a parameter that is not a functional interface is a witness for the type parameter.
     *
     * @return the interface, or {@code null} if the parameter is not declared with a type parameter or the call
     *         does not bind it to a functional interface
     */
    private ClassNode getFunctionalTypeArgument(final ClassNode receiver, final MethodNode method, final ArgumentListExpression arguments, final int index, final ClassNode parameterType) {
        if (!parameterType.isGenericsPlaceHolder()) return null;

        ClassNode type = applyGenericsContext(extractPlaceHoldersVisibleToDeclaration(receiver, method, arguments), parameterType);
        if (type.isGenericsPlaceHolder()) { // a type parameter of the method
            List<Expression> witnesses = new ArrayList<>(arguments.getExpressions());
            Parameter[] parameters = method.getParameters();
            for (int i = 0, n = witnesses.size(), last = parameters.length - 1; i < n; i += 1) {
                if (i == index) {
                    witnesses.set(i, nullX());
                } else if (last >= 0 && implementsInterfaceOrIsSubclassOf(getType(witnesses.get(i)), CLOSURE_TYPE)) {
                    ClassNode pType = parameters[Math.min(i, last)].getType();
                    if (pType.isArray() && i >= last) pType = pType.getComponentType();
                    if (!isSAMType(pType)) witnesses.set(i, nullX());
                }
            }
            GenericsType[] typeArguments = null;
            if (typeCheckingContext.getEnclosingMethodCall() instanceof MethodCallExpression call && call.getArguments() == arguments) {
                typeArguments = call.getGenericsTypes();
            }
            type = inferGenericsOfCall(receiver, method, args(witnesses), typeArguments, parameterType);
        }
        if (type == null || type.isGenericsPlaceHolder() || !isSAMType(type)
                || !implementsInterfaceOrIsSubclassOf(type, parameterType.redirect())) {
            return null;
        }
        return type;
    }

    private static LambdaExpression constructLambdaExpressionForMethodReference(final ClassNode functionalInterface, final MethodReferenceExpression methodReference) {
        Parameter[] parameters = findSAM(functionalInterface).getParameters();
        int nParameters = parameters.length;
        if (nParameters > 0) {
            parameters = new Parameter[nParameters];
            for (int i = 0; i < nParameters; i += 1)
                parameters[i] = new Parameter(dynamicType(), "p" + i);
        }
        return new LambdaExpression(parameters, GENERATED_EMPTY_STATEMENT);
    }

    /**
     * Whether {@code method} is the {@code copyWith(Map)} generated for a record or immutable class, which accepts
     * dotted keys as nested paths.
     */
    private static boolean isNestedCopyWith(final MethodNode method) {
        return method != null && "copyWith".equals(method.getName()) && isGenerated(method);
    }

    private void checkNamedParamsAnnotation(final Parameter param, final MapExpression args, final boolean nestedKeys) {
        if (!isOrImplements(param.getType(), MAP_TYPE)) return;
        List<MapEntryExpression> entryExpressions = args.getMapEntryExpressions();
        Map<Object, MapEntryExpression> entries = new LinkedHashMap<>();
        for (MapEntryExpression entry : entryExpressions) {
            Object key = entry.getKeyExpression();
            if (key instanceof ConstantExpression) {
                key = ((ConstantExpression) key).getValue();
            }
            entries.put(key, entry);
        }
        Map<String, ClassNode> collectedNames = new LinkedHashMap<>();
        for (AnnotationNode namedParam : namedParamAnnotations(param)) {
            processNamedParam(namedParam, entries, args, collectedNames);
        }
        if (!collectedNames.isEmpty()) {
            for (Map.Entry<Object, MapEntryExpression> entry : entries.entrySet()) {
                Object name = entry.getKey();
                if (collectedNames.containsKey(name)) continue;
                if (nestedKeys && name instanceof String && ((String) name).indexOf('.') > 0) {
                    checkNestedNamedParam((String) name, entry.getValue(), collectedNames); // GROOVY-12713
                } else {
                    addStaticTypeError("unexpected named arg: " + name, entry.getValue());
                }
            }
        }
    }

    /**
     * The {@code @NamedParam} annotations of a map parameter, written directly or inside {@code @NamedParams}.
     */
    private static List<AnnotationNode> namedParamAnnotations(final Parameter param) {
        List<AnnotationNode> result = new ArrayList<>();
        for (AnnotationNode next : param.getAnnotations(NAMED_PARAMS_CLASSNODE)) {
            if (!next.getClassNode().getName().equals(NamedParams.class.getName())) continue;
            Expression value = next.getMember("value");
            if (value instanceof AnnotationConstantExpression) {
                addNamedParamAnnotation((AnnotationConstantExpression) value, result);
            } else if (value instanceof ListExpression le) {
                for (Expression e : le.getExpressions()) {
                    if (e instanceof AnnotationConstantExpression) {
                        addNamedParamAnnotation((AnnotationConstantExpression) e, result);
                    }
                }
            }
        }
        for (AnnotationNode next : param.getAnnotations(NAMED_PARAM_CLASSNODE)) {
            if (next.getClassNode().getName().equals(NamedParam.class.getName())) {
                result.add(next);
            }
        }
        return result;
    }

    private static void addNamedParamAnnotation(final AnnotationConstantExpression value, final List<AnnotationNode> result) {
        AnnotationNode namedParam = (AnnotationNode) value.getValue();
        if (namedParam.getClassNode().getName().equals(NamedParam.class.getName())) result.add(namedParam);
    }

    /**
     * Checks a dotted key such as {@code 'address.city'}, which the nested {@code copyWith(Map)} of records and
     * immutable classes accepts as a path. Each segment must be a named parameter of the type
     * reached so far, and the value must suit the last segment's declared type. The walk stops, accepting the
     * key, at a segment whose type is unknown or whose {@code copyWith(Map)} declares no named parameters; the
     * runtime then checks the rest.
     */
    private void checkNestedNamedParam(final String key, final MapEntryExpression entry, final Map<String, ClassNode> rootNames) {
        String[] segments = key.split("\\.");
        Map<String, ClassNode> names = rootNames;
        ClassNode leafType = null;
        for (int i = 0, n = segments.length; i < n; i += 1) {
            if (!names.containsKey(segments[i])) {
                addStaticTypeError("unexpected named arg: " + key, entry);
                return;
            }
            leafType = names.get(segments[i]);
            if (i == n - 1) break;
            names = copyWithNamedParams(leafType);
            if (names == null) return;
        }
        if (leafType != null) {
            ClassNode argumentType = getDeclaredOrInferredType(entry.getValueExpression());
            if (!isAssignableTo(argumentType, leafType)) {
                addStaticTypeError("argument for named param '" + key + "' has type '" + prettyPrintType(argumentType) + "' but expected '" + prettyPrintType(leafType) + "'.", entry);
            }
        }
    }

    /** Metadata of a closure that is the block of nested {@code copyWith}: the record or immutable type copied. */
    private static final String COPY_WITH_BLOCK = "copyWith block";
    /** Metadata of a variable or property expression that names a component path inside such a block: the component's type. */
    private static final String COPY_WITH_PATH = "copyWith path";
    /** The delegate of a {@code copyWith} block at run time, and what reading a component path inside it returns. */
    private static final ClassNode COPY_WITH_RECORDER_TYPE = ClassHelper.make(CopyWithRecorder.class);

    /**
     * The block form of nested {@code copyWith}: {@code copyWith { address.city = 'x' }} on a type
     * whose {@code copyWith(Map)} declares its components as named parameters. The closure's delegate is a
     * {@link CopyWithRecorder}, which turns the assignments into the map form: it answers every property name, as a
     * component path, and none of the copied type's methods, so a method call goes to the closure's owner.
     */
    private static boolean isCopyWithBlock(final MethodNode mn, final Parameter[] params, final ClassNode receiver) {
        return isNestedCopyWith(mn) && params.length == 1 && CLOSURE_TYPE.equals(params[0].getType())
                && copyWithNamedParams(receiver) != null;
    }

    /**
     * The type copied by the {@code copyWith} block whose recorder answers a bare name here, or null. That is the
     * innermost enclosing closure, or a block around it reached through closures that have no delegate of their own.
     */
    private ClassNode copyWithBlockType() {
        for (TypeCheckingContext.EnclosingClosure enclosing : typeCheckingContext.getEnclosingClosureStack()) {
            ClosureExpression closure = enclosing.getClosureExpression();
            ClassNode blockType = closure.getNodeMetaData(COPY_WITH_BLOCK);
            if (blockType != null) return blockType;
            if (closure instanceof LambdaExpression || getDelegationMetadata(closure) != null) break;
        }
        return null;
    }

    /**
     * The type a component path inside a {@code copyWith} block has: its component's type when it is the target of
     * an assignment, which the recorder records, and otherwise the recorder that reading it returns at run time.
     */
    private ClassNode copyWithPathType(final Expression path, final ClassNode componentType) {
        BinaryExpression enclosing = typeCheckingContext.getEnclosingBinaryExpression();
        boolean assigned = enclosing != null && enclosing.getLeftExpression() == path && enclosing.getOperation().getType() == ASSIGN;
        return assigned ? componentType : COPY_WITH_RECORDER_TYPE;
    }

    /**
     * Inside a {@code copyWith} block, a bare name is a component of the copied type ({@code name = 'x'},
     * {@code address.city = 'y'}) and {@code old} is the original object. The block's recorder answers every such
     * name at run time, even one that also names a member of the enclosing class, so they are marked for dynamic
     * dispatch; {@code old} is the real object and only its lookup is dynamic. Any other name would be a component
     * path too, so it is an error: a member of the enclosing class needs a qualifier.
     */
    private boolean resolveCopyWithBlockVariable(final VariableExpression vexp, final String name) {
        ClassNode blockType = copyWithBlockType();
        if (blockType == null) return false;
        if (!(vexp.getAccessedVariable() instanceof DynamicVariable)) {
            vexp.setAccessedVariable(new DynamicVariable(name, false));
        }
        if ("old".equals(name)) {
            vexp.putNodeMetaData(DYNAMIC_RESOLUTION, blockType);
            storeType(vexp, blockType);
            return true;
        }
        Map<String, ClassNode> components = copyWithNamedParams(blockType);
        if (components == null || !components.containsKey(name)) {
            addStaticTypeError("No such property: " + name + " for class: " + prettyPrintTypeName(blockType)
                    + ". Inside copyWith { }, a qualifier is required to reference a member of the enclosing class.", vexp);
            return true;
        }
        ClassNode componentType = components.get(name) != null ? components.get(name) : OBJECT_TYPE;
        ClassNode type = copyWithPathType(vexp, componentType);
        vexp.putNodeMetaData(DYNAMIC_RESOLUTION, type);
        vexp.putNodeMetaData(COPY_WITH_PATH, componentType);
        storeType(vexp, type);
        return true;
    }

    /**
     * Inside a {@code copyWith} block, a property of a component path ({@code address.city}) must be a component of
     * that path's type, which the type's {@code copyWith(Map)} declares; the path stays dynamic, since the recorder
     * answers it at run time.
     */
    private boolean resolveCopyWithBlockPath(final PropertyExpression expression) {
        ClassNode blockType = copyWithBlockType();
        String name = expression.getPropertyAsString();
        if (blockType == null || name == null || !isCopyWithComponentPath(expression.getObjectExpression(), blockType)) return false;
        Expression object = expression.getObjectExpression();
        if (object.getNodeMetaData(COPY_WITH_PATH) == null) {
            object.visit(this); // types and marks the path up to here, as existsProperty would have
            if (object.getNodeMetaData(COPY_WITH_PATH) == null) return false;
        }
        ClassNode objectType = object.getNodeMetaData(COPY_WITH_PATH);
        Map<String, ClassNode> components = copyWithNamedParams(objectType);
        if (components == null || !components.containsKey(name)) {
            addStaticTypeError("No such property: " + name + " for class: " + prettyPrintTypeName(objectType), expression);
            return true;
        }
        ClassNode componentType = components.get(name) != null ? components.get(name) : OBJECT_TYPE;
        ClassNode type = copyWithPathType(expression, componentType);
        expression.putNodeMetaData(DYNAMIC_RESOLUTION, type);
        expression.putNodeMetaData(COPY_WITH_PATH, componentType);
        storeType(expression, type);
        return true;
    }

    /** Whether a bare name or a chain of properties starts at a component of the block's type (not at {@code old}). */
    private static boolean isCopyWithComponentPath(Expression expression, final ClassNode blockType) {
        while (expression instanceof PropertyExpression pexp) expression = pexp.getObjectExpression();
        if (!(expression instanceof VariableExpression vexp) || !(vexp.getAccessedVariable() instanceof DynamicVariable)) return false;
        Map<String, ClassNode> components = copyWithNamedParams(blockType);
        return components != null && components.containsKey(vexp.getName());
    }

    /**
     * Inside a {@code copyWith} block, {@code path.modify { it... }} computes a component's new value from its
     * current one: the closure's parameter and result are of the component's type and the call is answered by the
     * recorder, even when the component's type has a {@code modify} method of its own.
     */
    private List<MethodNode> resolveCopyWithBlockModify(final MethodCallExpression call, final String name, final ArgumentListExpression arguments) {
        ClassNode componentType = call.getObjectExpression().getNodeMetaData(COPY_WITH_PATH);
        if (!"modify".equals(name) || componentType == null) return Collections.emptyList();
        List<Expression> expressions = arguments.getExpressions();
        if (expressions.size() != 1 || !(expressions.get(0) instanceof ClosureExpression closure)) return Collections.emptyList();
        closure.putNodeMetaData(CLOSURE_ARGUMENTS, new ClassNode[]{componentType});
        call.putNodeMetaData(DYNAMIC_RESOLUTION, OBJECT_TYPE);
        Parameter block = new Parameter(GenericsUtils.makeClassSafeWithGenerics(CLOSURE_TYPE, new GenericsType(getWrapper(componentType))), "block");
        MethodNode modify = new MethodNode("modify", 0, OBJECT_TYPE, new Parameter[]{block}, ClassNode.EMPTY_ARRAY, null);
        modify.setDeclaringClass(COPY_WITH_RECORDER_TYPE); // a virtual method, as a type checking extension's makeDynamic would return
        return List.of(modify);
    }

    /**
     * The named parameters, by name, of {@code type}'s one-argument {@code copyWith(Map)}; null when the type is
     * unknown or declares no such method with {@code @NamedParam}s.
     */
    private static Map<String, ClassNode> copyWithNamedParams(final ClassNode type) {
        if (type == null) return null;
        for (MethodNode method : type.getMethods("copyWith")) {
            Parameter[] parameters = method.getParameters();
            if (parameters.length != 1 || !isOrImplements(parameters[0].getType(), MAP_TYPE)) continue;
            Map<String, ClassNode> names = new LinkedHashMap<>();
            for (AnnotationNode namedParam : namedParamAnnotations(parameters[0])) {
                ConstantExpression constX = (ConstantExpression) namedParam.getMember("value");
                if (constX == null) continue;
                ClassExpression typeX = (ClassExpression) namedParam.getMember("type");
                names.put((String) constX.getValue(), typeX != null ? typeX.getType() : null);
            }
            if (!names.isEmpty()) return names;
        }
        return null;
    }

    private void processNamedParam(final AnnotationNode namedParam, final Map<Object, MapEntryExpression> entries, final MapExpression args, final Map<String, ClassNode> collectedNames) {
        String name = null;
        boolean required = false;
        ClassNode expectedType = null;
        ConstantExpression constX = (ConstantExpression) namedParam.getMember("value");
        if (constX != null) {
            name = (String) constX.getValue();
        }
        constX = (ConstantExpression) namedParam.getMember("required");
        if (constX != null) {
            required = (Boolean) constX.getValue();
        }
        ClassExpression typeX = (ClassExpression) namedParam.getMember("type");
        if (typeX != null) {
            expectedType = typeX.getType();
        }
        if (name != null) {
            collectedNames.put(name, expectedType);
        }
        if (!entries.containsKey(name)) {
            if (required) {
                addStaticTypeError("required named param '" + name + "' not found.", args);
            }
        } else if (expectedType != null) {
            MapEntryExpression entry = entries.get(name);
            ClassNode argumentType = getDeclaredOrInferredType(entry.getValueExpression());
            if (!isAssignableTo(argumentType, expectedType)) {
                addStaticTypeError("argument for named param '" + name + "' has type '" + prettyPrintType(argumentType) + "' but expected '" + prettyPrintType(expectedType) + "'.", entry);
            }
        }
    }

    /**
     * Performs type inference on closure argument types whenever code like this
     * is found: <code>foo.collect { it.toUpperCase() }</code>.
     * <p>
     * In this case the type checker tries to find if the {@code collect} method
     * has its {@link Closure} argument annotated with {@link ClosureParams}. If
     * so, then additional type inference can be performed and the type of
     * {@code it} may be inferred.
     *
     * @param receiver
     * @param arguments
     * @param expression closure or lambda expression for which the argument types should be inferred
     * @param target     parameter which may provide {@link ClosureParams} annotation or SAM type
     * @param method     method that declares {@code target}
     */
    protected void inferClosureParameterTypes(final ClassNode receiver, final Expression arguments, final ClosureExpression expression, final Parameter target, final MethodNode method) {
        List<AnnotationNode> annotations = target.getAnnotations(CLOSUREPARAMS_CLASSNODE);
        if (annotations != null && !annotations.isEmpty()) {
            for (AnnotationNode annotation : annotations) {
                Expression value = annotation.getMember("value");
                Expression options = annotation.getMember("options");
                Expression conflictResolver = annotation.getMember("conflictResolutionStrategy");
                processClosureParams(receiver, arguments, expression, method, value, conflictResolver, options);
            }
        } else if (isSAMType(target.getOriginType())) { // SAM-type coercion
            boolean isConstructor = method.isConstructor();
            boolean hasTypeArguments = asBoolean(receiver.getGenericsTypes());
            Map<GenericsTypeName, GenericsType> context = isConstructor && !hasTypeArguments ? new HashMap<>() // GROOVY-10699
                                                        : extractPlaceHoldersVisibleToDeclaration(receiver, method, arguments);
            GenericsType[] typeParameters = isConstructor ? method.getDeclaringClass().getGenericsTypes() : applyGenericsContext(context, method.getGenericsTypes());

            if (typeParameters != null) {
                boolean typeParametersResolved = false;
                // first check for explicit type arguments
                if (isConstructor) {
                    Expression emc = typeCheckingContext.getEnclosingMethodCall();
                    if (emc instanceof ConstructorCallExpression cce) {
                        GenericsType[] typeArguments = cce.getGenericsTypes();
                        if (typeArguments != null) {
                            GenericsType[] methodTypeParameters = method.getGenericsTypes();
                            if (methodTypeParameters != null && methodTypeParameters.length == typeArguments.length) {
                                typeParametersResolved = true;
                                for (int i = 0; i < methodTypeParameters.length; i += 1) {
                                    context.put(new GenericsTypeName(methodTypeParameters[i].getName()), typeArguments[i]);
                                }
                            }
                        }
                    }
                    if (!typeParametersResolved) {
                        typeParametersResolved = hasTypeArguments;
                    }
                } else {
                    Expression emc = typeCheckingContext.getEnclosingMethodCall();
                    if (emc instanceof MethodCallExpression mce) {
                        if (mce.getArguments() == arguments) {
                            GenericsType[] typeArguments = mce.getGenericsTypes();
                            if (typeArguments != null) {
                                int n = typeParameters.length;
                                if (n == typeArguments.length) {
                                    typeParametersResolved = true;
                                    for (int i = 0; i < n; i += 1) {
                                        context.put(new GenericsTypeName(typeParameters[i].getName()), typeArguments[i]);
                                    }
                                }
                            }
                        }
                    }
                }
                if (!typeParametersResolved) {
                    // check for implicit type arguments
                    int i = -1; Parameter[] p = method.getParameters();
                    for (Expression argument : (ArgumentListExpression) arguments) { i += 1;
                        if (isNullConstant(argument)) continue;

                        ClassNode pType = p[Math.min(i, p.length - 1)].getType();
                        Map<GenericsTypeName, GenericsType> gc = new HashMap<>();
                        extractGenericsConnections(gc, wrapTypeIfNecessary(getType(argument)), pType);
                        // GROOVY-10436: extract generics connections from closure parameter declaration(s)
                        if ((argument == expression || argument instanceof ClosureExpression) && isSAMType(pType)) {
                            Parameter[] q = getParametersSafe((ClosureExpression) argument);
                            ClassNode[] r = extractTypesFromParameters(q); // maybe typed
                            ClassNode[] s = GenericsUtils.parameterizeSAM(pType).getV1();
                            for (int j = 0; j < r.length && j < s.length; j += 1)
                                if (!q[j].isDynamicTyped()) extractGenericsConnections(gc, r[j], s[j]);
                        }

                        gc.forEach((key, gt) -> {
                            for (GenericsType tp : typeParameters) {
                                if (tp.getName().equals(key.getName())) {
                                    context.putIfAbsent(key, gt); // TODO: merge
                                    break;
                                }
                            }
                        });
                    }

                    // an extension method's receiver is its self argument, which is not in arguments
                    if (method instanceof ExtensionMethodNode extension && !extension.isStaticExtension()) {
                        Map<GenericsTypeName, GenericsType> gc = new HashMap<>();
                        extractGenericsConnections(gc, wrapTypeIfNecessary(receiver),
                                extension.getExtensionMethodNode().getParameters()[0].getType());
                        gc.forEach((key, gt) -> {
                            for (GenericsType tp : typeParameters) {
                                if (tp.getName().equals(key.getName())) {
                                    context.putIfAbsent(key, gt);
                                    break;
                                }
                            }
                        });
                    }

                    if (!isConstructor && isArgument(expression, arguments)) { // GROOVY-12727: the type the call's value is assigned, returned or cast to
                        extractGenericsConnectionsFromCallTarget(arguments, method.getReturnType(), typeParameters, context);
                    }

                    for (GenericsType tp : typeParameters) {
                        GenericsTypeName name = new GenericsTypeName(tp.getName());
                        context.computeIfAbsent(name, x -> fullyResolve(tp, context));
                    }
                }
            }

            ClassNode[] paramTypes = expression.getNodeMetaData(CLOSURE_ARGUMENTS);
            if (paramTypes == null) {
                ClassNode targetType = target.getType();
                if (targetType != null && targetType.isGenericsPlaceHolder())
                    targetType = getCombinedBoundType(targetType.asGenericsType());
                targetType = applyGenericsContext(context, targetType); // fill "T"
                inferParameterAndReturnTypesOfClosureOnRHS(targetType, expression);
            }
        }
    }

    /**
     * Tells whether {@code expression} is one of {@code arguments}; the lambda made for a method reference is not.
     */
    private static boolean isArgument(final Expression expression, final Expression arguments) {
        for (Expression argument : (ArgumentListExpression) arguments) {
            if (argument == expression) return true;
        }
        return false;
    }

    /**
     * Adds to {@code context} the type parameters that the call's target type determines through the method's
     * return type, for those the arguments left unresolved. A target type argument {@code ? super X} or
     * {@code ? extends X} determines {@code X}, one without a bound nothing; a type outside the bounds of the
     * type parameter is not taken.
     */
    private void extractGenericsConnectionsFromCallTarget(final Expression arguments, final ClassNode returnType,
            final GenericsType[] typeParameters, final Map<GenericsTypeName, GenericsType> context) {
        Expression call = typeCheckingContext.getEnclosingMethodCall();
        if (!(call instanceof MethodCall) || ((MethodCall) call).getArguments() != arguments) return;
        ClassNode targetType = call.getNodeMetaData(CALL_TARGET_TYPE);
        if (targetType == null) return;
        targetType = wrapTypeIfNecessary(targetType);

        ClassNode declaredType = returnType;
        if (!declaredType.isGenericsPlaceHolder() && !declaredType.equals(targetType)) {
            if (!implementsInterfaceOrIsSubclassOf(declaredType, targetType)) return;
            declaredType = GenericsUtils.parameterizeType(declaredType, targetType);
        }
        Map<GenericsTypeName, GenericsType> connections = new HashMap<>();
        extractGenericsConnections(connections, targetType, declaredType);
        connections.forEach((key, gt) -> {
            if (gt.isWildcard()) {
                ClassNode bound = gt.getLowerBound(); // "? super X"
                if (bound == null) { // "? extends X"
                    ClassNode[] upperBounds = gt.getUpperBounds();
                    if (upperBounds == null || upperBounds.length != 1 || isObjectType(upperBounds[0])) return;
                    bound = upperBounds[0];
                }
                gt = new GenericsType(bound);
            }
            ClassNode witness = gt.getType();
            if (witness.isGenericsPlaceHolder()) witness = witness.redirect(); // its bound
            for (GenericsType tp : typeParameters) {
                if (tp.getName().equals(key.getName())) {
                    if (tp.isCompatibleWith(witness)) context.putIfAbsent(key, gt); // within the bounds of the type parameter
                    break;
                }
            }
        });
    }

    private void processClosureParams(final ClassNode receiver, final Expression arguments, final ClosureExpression expression, final MethodNode selectedMethod, final Expression hintClass, final Expression resolverClass, final Expression options) {
        Parameter[] parameters = hasImplicitParameter(expression) ? new Parameter[]{new Parameter(dynamicType(),"it")} : getParametersSafe(expression);

        List<ClassNode[]> closureSignatures = new LinkedList<>(getSignaturesFromHint(selectedMethod, hintClass, options, expression));
        List<ClassNode[]> candidates = new LinkedList<>();
        for (var it = closureSignatures.listIterator(); it.hasNext();) { ClassNode[] signature = it.next();
            resolveGenericsFromTypeHint(receiver, arguments, selectedMethod, signature);
            if (parameters.length == signature.length) {
                candidates.add(signature);
            }
            if ((parameters.length != 1 || !isObjectType(parameters[0].getOriginType()))
                    && signature.length == 1 && isOrImplements(signature[0], LIST_TYPE)) {
                // list element(s) spread across closure parameter(s) : ClosureMetaClass
                int itemCount = TUPLE_TYPES.indexOf(signature[0]);
                if (itemCount >= 0) { // GROOVY-11090: Tuple[0-16]
                    if (itemCount != parameters.length) {
                        // for param count error messages
                        it.add(new ClassNode[itemCount]);
                        continue;
                    }
                    GenericsType[] spec = signature[0].getGenericsTypes();
                    if (spec != null) { // edge case: Tuple0 falls through
                        signature = Arrays.stream(spec).map(GenericsType::getType).toArray(ClassNode[]::new);
                        candidates.add(signature);
                        continue;
                    }
                }
                ClassNode itemType = inferLoopElementType(signature[0]);
                signature = new ClassNode[parameters.length];
                Arrays.fill(signature, itemType);
                candidates.add(signature);
            }
        }

        if (candidates.isEmpty() && !closureSignatures.isEmpty()) {
            String spec = closureSignatures.stream().mapToInt(sig -> sig.length).distinct()
                                           .sorted().mapToObj(Integer::toString).collect(Collectors.joining(" or "));
            addError("Incorrect number of parameters. Expected " + spec + " but found " + parameters.length, expression);
        }

        if (candidates.size() > 1) {
            closureSignatures = new ArrayList<>(candidates);
            for (Iterator<ClassNode[]> candIt = candidates.iterator(); candIt.hasNext(); ) {
                ClassNode[] inferredTypes = candIt.next();
                for (int i = 0; i < inferredTypes.length; i += 1) {
                    ClassNode inferredType = inferredTypes[i], parameterType = parameters[i].getOriginType();
                    if (parameterType.getGenericsTypes() != null) parameterType = GenericsUtils.nonGeneric(parameterType);
                    if (!typeCheckMethodArgumentWithGenerics(parameterType, inferredType, false)) { candIt.remove(); break; }
                }
            }
            if (candidates.size() > 1 && resolverClass instanceof ClassExpression) {
                candidates = resolveWithResolver(candidates, receiver, arguments, expression, selectedMethod, resolverClass, options);
            }
            if (candidates.isEmpty()) {
                String actual = toMethodParametersString("", extractTypesFromParameters(parameters));
                String expect = closureSignatures.stream().map(sig -> toMethodParametersString("",sig)).collect(Collectors.joining(" or "));
                addStaticTypeError("Incorrect parameter type(s). Expected " + expect + " but found " + actual, expression); // at least one fails
            } else if (candidates.size() > 1) {
                addError("Ambiguous prototypes for closure. More than one target method matches. Please use explicit argument types.", expression);
            }
        }

        if (candidates.size() == 1) {
            ClassNode[] inferredTypes = candidates.get(0);
            if (inferredTypes.length == 1 && hasImplicitParameter(expression)) {
                expression.putNodeMetaData(CLOSURE_ARGUMENTS, inferredTypes);
            } else {
                for (int i = 0; i < inferredTypes.length; i += 1) {
                    if (isDynamicTyped(inferredTypes[i])) continue; // GROOVY-6939
                    checkParamType(parameters[i], inferredTypes[i], false, false);
                    typeCheckingContext.controlStructureVariables.put(parameters[i], inferredTypes[i]);
                }
            }
        }
    }

    private List<ClassNode[]> getSignaturesFromHint(final MethodNode method, final Expression hintType, final Expression options, final ASTNode usage) {
        String hintTypeName = hintType.getText();
        try {
            @SuppressWarnings("unchecked")
            // load hint class using compiler's ClassLoader
            Class<? extends ClosureSignatureHint> hintClass = (Class<? extends ClosureSignatureHint>) getTransformLoader().loadClass(hintTypeName);
            ClosureSignatureHint hint = hintClass.getDeclaredConstructor().newInstance();
            return hint.getClosureSignatures(
                    method instanceof ExtensionMethodNode ? ((ExtensionMethodNode) method).getExtensionMethodNode() : method,
                    typeCheckingContext.getSource(),
                    typeCheckingContext.getCompilationUnit(),
                    convertToStringArray(options),
                    usage);
        } catch (ReflectiveOperationException e) {
            throw new GroovyBugError(e);
        }
    }

    private List<ClassNode[]> resolveWithResolver(final List<ClassNode[]> candidates, final ClassNode receiver, final Expression arguments, final ClosureExpression expression, final MethodNode method, final Expression resolverType, final Expression options) {
        String resolverTypeName = resolverType.getText();
        try {
            @SuppressWarnings("unchecked")
            // load conflict resolver class using compiler's ClassLoader
            Class<? extends ClosureSignatureConflictResolver> resolverClass = (Class<? extends ClosureSignatureConflictResolver>) getTransformLoader().loadClass(resolverTypeName);
            ClosureSignatureConflictResolver resolver = resolverClass.getDeclaredConstructor().newInstance();
            return resolver.resolve(
                    candidates,
                    receiver,
                    arguments,
                    expression,
                    method instanceof ExtensionMethodNode ? ((ExtensionMethodNode) method).getExtensionMethodNode() : method,
                    typeCheckingContext.getSource(),
                    typeCheckingContext.getCompilationUnit(),
                    convertToStringArray(options));
        } catch (ReflectiveOperationException e) {
            throw new GroovyBugError(e);
        }
    }

    private static String[] convertToStringArray(final Expression options) {
        if (options == null) {
            return ResolveVisitor.EMPTY_STRING_ARRAY;
        }
        if (options instanceof ConstantExpression) {
            return new String[]{options.getText()};
        }
        if (options instanceof ListExpression) {
            return ((ListExpression) options).getExpressions().stream().map(Expression::getText).toArray(String[]::new);
        }
        throw new IllegalArgumentException("Unexpected options for @ClosureParams:" + options);
    }

    private ClassLoader getTransformLoader() {
        CompilationUnit compilationUnit = typeCheckingContext.getCompilationUnit();
        ClassLoader loader = compilationUnit != null ? compilationUnit.getTransformLoader() : null;
        return loader != null ? loader : getSourceUnit().getClassLoader();
    }

    /**
     * Computes the inferred types of the closure parameters using the following trick:
     * <ol>
     * <li> creates a dummy MethodNode for which the return type is a class node
     *      for which the generic types are the types returned by the hint
     * <li> calls {@link #inferReturnTypeGenerics}
     * <li> returns inferred types from the result
     * </ol>
     * In practice it could be done differently but it has the main advantage of
     * reusing existing code, hence reducing the amount of code to debug in case
     * of failure.
     */
    private void resolveGenericsFromTypeHint(final ClassNode receiver, final Expression arguments, final MethodNode selectedMethod, final ClassNode[] signature) {
        ClassNode returnType = new ClassNode("ClForInference$" + UNIQUE_LONG.incrementAndGet(), 0, null).getPlainNodeReference();
        returnType.setGenericsTypes(Arrays.stream(signature).map(ClassNode::asGenericsType).toArray(GenericsType[]::new));

        MethodNode methodNode = selectedMethod instanceof ExtensionMethodNode ? ((ExtensionMethodNode) selectedMethod).getExtensionMethodNode() : selectedMethod;
        methodNode = new MethodNode("$$", methodNode.getModifiers(), returnType, methodNode.getParameters(), methodNode.getExceptions(), null);
        methodNode.setDeclaringClass(selectedMethod.getDeclaringClass());
        methodNode.setGenericsTypes(selectedMethod.getGenericsTypes());
        if (selectedMethod instanceof ExtensionMethodNode) {
            methodNode = new ExtensionMethodNode(
                    methodNode,
                    methodNode.getName(),
                    methodNode.getModifiers(),
                    returnType,
                    selectedMethod.getParameters(),
                    selectedMethod.getExceptions(),
                    null,
                    ((ExtensionMethodNode) selectedMethod).isStaticExtension()
            );
            methodNode.setDeclaringClass(selectedMethod.getDeclaringClass());
            methodNode.setGenericsTypes(selectedMethod.getGenericsTypes());
        }

        GenericsType[] typeArguments = null;
        Expression emc = typeCheckingContext.getEnclosingMethodCall(); // GROOVY-7789, GROOVY-11168
        if (emc instanceof MethodCallExpression call) {
            if (arguments == call.getArguments() || InvocationWriter.makeArgumentList(arguments).getExpressions().stream().anyMatch(arg ->
                    arg instanceof ClosureExpression && DefaultGroovyMethods.contains(InvocationWriter.makeArgumentList(call.getArguments()), arg)))
                typeArguments = call.getGenericsTypes();
        } else if (emc instanceof ConstructorCallExpression call) {
            if (arguments == call.getArguments() || InvocationWriter.makeArgumentList(arguments).getExpressions().stream().anyMatch(arg ->
                    arg instanceof ClosureExpression && DefaultGroovyMethods.contains(InvocationWriter.makeArgumentList(call.getArguments()), arg)))
                typeArguments = call.getGenericsTypes();
        }

        returnType = inferReturnTypeGenerics(receiver, methodNode, arguments, typeArguments);
        GenericsType[] returnTypeGenerics = returnType.getGenericsTypes();
        for (int i = 0, n = returnTypeGenerics.length; i < n; i += 1) {
            GenericsType gt = returnTypeGenerics[i];
            if (gt.isPlaceholder()) { // GROOVY-9968, GROOVY-10528, et al.
                signature[i] = gt.getUpperBounds() != null ? gt.getUpperBounds()[0] : gt.getType().redirect();
            } else {
                signature[i] = getCombinedBoundType(gt);
            }
        }
    }

    private void checkClosureWithDelegatesTo(final ClassNode receiver, final MethodNode mn, final ArgumentListExpression arguments, final Parameter[] params, final Expression expression, final Parameter param) {
        if (isCopyWithBlock(mn, params, receiver)) { // GROOVY-12713
            expression.putNodeMetaData(DELEGATION_METADATA, newDelegationMetadata(COPY_WITH_RECORDER_TYPE, Closure.DELEGATE_FIRST));
            expression.putNodeMetaData(COPY_WITH_BLOCK, receiver);
            return;
        }
        List<AnnotationNode> annotations = param.getAnnotations(DELEGATES_TO);
        if (annotations != null && !annotations.isEmpty()) {
            for (AnnotationNode annotation : annotations) {
                // in theory, there can only be one annotation of that type
                Expression value = annotation.getMember("value");
                Expression strategy = annotation.getMember("strategy");
                Expression genericTypeIndex = annotation.getMember("genericTypeIndex");
                Expression type = annotation.getMember("type");
                Integer stInt = Closure.OWNER_FIRST;
                if (strategy != null) {
                    stInt = (Integer) evaluateExpression(castX(Integer_TYPE, strategy), getSourceUnit().getConfiguration(), getSourceUnit().getClassLoader());
                }
                if (value instanceof ClassExpression && !value.getType().equals(DELEGATES_TO_TARGET)) {
                    if (genericTypeIndex != null) {
                        addStaticTypeError("Cannot use @DelegatesTo(genericTypeIndex=" + genericTypeIndex.getText()
                                + ") without @DelegatesTo.Target because generic argument types are not available at runtime", value);
                    }
                    // temporarily store the delegation strategy and the delegate type
                    expression.putNodeMetaData(DELEGATION_METADATA, newDelegationMetadata(value.getType(), stInt));
                } else if (type != null && !"".equals(type.getText()) && type instanceof ConstantExpression) {
                    String typeString = type.getText();
                    ClassNode[] resolved = GenericsUtils.parseClassNodesFromString(
                            typeString,
                            getSourceUnit(),
                            typeCheckingContext.getCompilationUnit(),
                            mn,
                            type
                    );
                    if (resolved != null) {
                        if (resolved.length == 1) {
                            resolveGenericsFromTypeHint(receiver, arguments, mn, resolved);
                            expression.putNodeMetaData(DELEGATION_METADATA, newDelegationMetadata(resolved[0], stInt));
                        } else {
                            addStaticTypeError("Incorrect type hint found in method " + mn, type);
                        }
                    }
                } else {
                    List<Expression> expressions = arguments.getExpressions();
                    int expressionsSize = expressions.size();
                    Expression parameter = annotation.getMember("target");
                    String parameterName = parameter instanceof ConstantExpression ? parameter.getText() : "";
                    // todo: handle vargs!
                    for (int j = 0, paramsLength = params.length; j < paramsLength; j++) {
                        Parameter methodParam = params[j];
                        List<AnnotationNode> targets = methodParam.getAnnotations(DELEGATES_TO_TARGET);
                        if (targets != null && targets.size() == 1) {
                            AnnotationNode targetAnnotation = targets.get(0); // @DelegatesTo.Target Obj foo
                            Expression idMember = targetAnnotation.getMember("value");
                            String id = idMember instanceof ConstantExpression ? idMember.getText() : "";
                            if (id.equals(parameterName)) {
                                if (j < expressionsSize) {
                                    Expression actualArgument = expressions.get(j);
                                    ClassNode actualType = getType(actualArgument);
                                    if (genericTypeIndex instanceof ConstantExpression) {
                                        int gti = Integer.parseInt(genericTypeIndex.getText());
                                        ClassNode paramType = methodParam.getType(); // type annotated with @DelegatesTo.Target
                                        GenericsType[] genericsTypes = paramType.getGenericsTypes();
                                        if (genericsTypes == null) {
                                            addStaticTypeError("Cannot use @DelegatesTo(genericTypeIndex=" + genericTypeIndex.getText()
                                                    + ") with a type that doesn't use generics", methodParam);
                                        } else if (gti < 0 || gti >= genericsTypes.length) {
                                            addStaticTypeError("Index of generic type @DelegatesTo(genericTypeIndex=" + genericTypeIndex.getText()
                                                    + ") " + (gti < 0 ? "lower" : "greater") + " than those of the selected type", methodParam);
                                        } else {
                                            ClassNode pType = GenericsUtils.parameterizeType(actualType, paramType);
                                            GenericsType[] pTypeGenerics = pType.getGenericsTypes();
                                            if (pTypeGenerics != null && pTypeGenerics.length > gti) {
                                                actualType = pTypeGenerics[gti].getType();
                                            } else {
                                                addStaticTypeError("Unable to map actual type [" + prettyPrintType(actualType) + "] onto " + prettyPrintType(paramType), methodParam);
                                            }
                                        }
                                    }
                                    expression.putNodeMetaData(DELEGATION_METADATA, newDelegationMetadata(actualType, stInt));
                                    break;
                                }
                            }
                        }
                    }
                    if (expression.getNodeMetaData(DELEGATION_METADATA) == null) {
                        addError("Not enough arguments found for a @DelegatesTo method call. Please check that you either use an explicit class or @DelegatesTo.Target with a correct id", annotation);
                    }
                }
            }
        }
    }

    /**
     * Adds candidate receivers derived from owner chains.
     */
    protected void addReceivers(final List<Receiver<String>> receivers, final Collection<Receiver<String>> owners, final boolean implicitThis) {
        if (!implicitThis || typeCheckingContext.delegationMetadata == null) {
            receivers.addAll(owners);
        } else {
            addReceivers(receivers, owners, typeCheckingContext.delegationMetadata, "");
        }
    }

    private static void addReceivers(final List<Receiver<String>> receivers, final Collection<Receiver<String>> owners, final DelegationMetadata dmd, final String path) {
        int strategy = dmd.getStrategy();
        switch (strategy) {
          case Closure.TO_SELF:
            if (!path.isEmpty()) { // an enclosing closure that resolves to itself answers for a nested closure
                receivers.add(new Receiver<>(CLOSURE_TYPE.getPlainNodeReference(), path.substring(0, path.length() - 1)));
            }
            break;
          case Closure.DELEGATE_ONLY:
          case Closure.DELEGATE_FIRST:
            addDelegateReceiver(receivers, dmd.getType(), path + "delegate");
            if (strategy == Closure.DELEGATE_FIRST) {
                if (dmd.getParent() == null) {
                    receivers.addAll(owners);
                } else {
                  //receivers.add(new Receiver<String>(CLOSURE_TYPE, path + "owner"));
                    addReceivers(receivers, owners, dmd.getParent(), path + "owner.");
                }
            }
            break;
          case Closure.OWNER_ONLY:
          case Closure.OWNER_FIRST:
            if (dmd.getParent() == null) {
                receivers.addAll(owners);
            } else {
              //receivers.add(new Receiver<String>(CLOSURE_TYPE, path + "owner"));
                addReceivers(receivers, owners, dmd.getParent(), path + "owner.");
            }
            if (strategy == Closure.OWNER_FIRST) {
                addDelegateReceiver(receivers, dmd.getType(), path + "delegate");
            }
            break;
        }
    }

    /**
     * Tells whether the given enclosing closure is a lambda that is statically
     * compiled to a native lambda. In such a lambda, as in Java, a method of the
     * enclosing class comes before one of {@code Closure}. A lambda in dynamic or
     * type-checked code, or one without a functional interface type, is a closure
     * at run time, where the closure's own methods come first.
     */
    private boolean isNativeLambda(final TypeCheckingContext.EnclosingClosure enclosingClosure) {
        ClosureExpression closure = enclosingClosure.getClosureExpression();
        return closure instanceof LambdaExpression && isStaticDispatchScope()
                && isFunctionalInterface(closure.getNodeMetaData(PARAMETER_TYPE));
    }

    /**
     * Tells whether a receiver path like {@code owner.delegate} goes through the
     * owner of a lambda that is statically compiled to a native lambda. The owner
     * of such a lambda is the enclosing instance, not the enclosing closure.
     */
    private boolean isBeyondNativeLambda(final String path) {
        if (path != null) {
            List<TypeCheckingContext.EnclosingClosure> enclosingClosures = typeCheckingContext.getEnclosingClosureStack();
            for (int i = 0, j = 0; i < enclosingClosures.size() && path.startsWith("owner.", j); i += 1, j += 6) {
                if (isNativeLambda(enclosingClosures.get(i))) return true;
            }
        }
        return false;
    }

    /**
     * Tells whether the name and argument types select a public instance method
     * of {@code Object}, like {@code toString()}.
     */
    private static boolean isObjectMethodCall(final String name, final ClassNode[] args) {
        for (MethodNode method : chooseBestMethod(OBJECT_TYPE, OBJECT_TYPE.getMethods(name), args)) {
            if (method.isPublic() && !method.isStatic()) return true;
        }
        return false;
    }

    /**
     * Removes the receivers that a method of {@code Object} called in a native
     * lambda does not go to. Such a method is the enclosing instance's, as in
     * Java, not that of the delegate of a closure around the lambda. Likewise
     * a method that extends {@code Object}, like {@code println()}, unless the
     * delegate declares it.
     *
     * @return whether a receiver was removed
     */
    private boolean removeReceiversBeyondNativeLambda(final List<Receiver<String>> receivers, final String name, final ClassNode[] args) {
        boolean objectMethod = isObjectMethodCall(name, args);
        return receivers.removeIf(r -> isBeyondNativeLambda(r.getData())
                && (objectMethod || isObjectExtensionMethodCall(r.getType(), name, args)));
    }

    /**
     * Tells whether the name and argument types select, for a receiver of the
     * given type, an instance extension method of {@code Object}, like
     * {@code println()}.
     */
    private boolean isObjectExtensionMethodCall(final ClassNode receiverType, final String name, final ClassNode[] args) {
        List<MethodNode> methods = findMethod(isClassType(receiverType) ? receiverType.getPlainNodeReference() : receiverType, name, args);
        if (methods.isEmpty()) return false;
        for (MethodNode method : methods) {
            if (!(method instanceof ExtensionMethodNode extensionMethod) || extensionMethod.isStaticExtension()
                    || !isObjectType(extensionMethod.getExtensionMethodNode().getParameters()[0].getType())) return false;
        }
        return true;
    }

    /**
     * Tells whether an implicit-this method call finds a method on the delegate,
     * owner or enclosing class.
     */
    private boolean hasReceiverMethod(final Expression objectExpression, final String name, final ClassNode[] args) {
        List<Receiver<String>> receivers = new ArrayList<>();
        addReceivers(receivers, makeOwnerList(objectExpression), true);
        for (Receiver<String> receiver : receivers) {
            List<MethodNode> methods = findMethod(receiver.getType().getPlainNodeReference(), name, args);
            if (!allowStaticAccessToMember(methods, !receiver.isObject()).isEmpty()) return true;
        }
        return false;
    }

    private static void addDelegateReceiver(final List<Receiver<String>> receivers, final ClassNode delegate, final String path) {
        if (isClassClassNodeWrappingConcreteType(delegate)) { // GROOVY-11393: Type from Class<Type>
            receivers.add(new Receiver<>(delegate.getGenericsTypes()[0].getType(), false, path));
        }
        if (receivers.stream().map(Receiver::getType).noneMatch(delegate::equals)) {
            receivers.add(new Receiver<>(delegate, path));
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitMethodCallExpression(final MethodCallExpression call) {
        String name = call.getMethodAsString();
        if (name == null) {
            addStaticTypeError("Cannot resolve dynamic method name at compile time", call.getMethod());
            return;
        }
        if (extension.beforeMethodCall(call)) {
            extension.afterMethodCall(call);
            return;
        }
        typeCheckingContext.pushEnclosingMethodCall(call);
        Expression objectExpression = call.getObjectExpression();

        objectExpression.visit(this);
        call.getMethod().visit(this);

        ClassNode receiver = getType(objectExpression);
        if (objectExpression instanceof ConstructorCallExpression) { // GROOVY-10228
            inferDiamondType((ConstructorCallExpression) objectExpression, receiver.getPlainNodeReference());
        }
        if (call.isSpreadSafe()) {
            ClassNode componentType = inferComponentType(receiver, null);
            if (componentType == null) {
                addStaticTypeError("Spread-dot operator can only be used on iterable types", objectExpression);
            } else {
                MethodCallExpression subcall = callX(varX("item", componentType), name, call.getArguments());
                subcall.setLineNumber(call.getLineNumber()); subcall.setColumnNumber(call.getColumnNumber());
                subcall.setImplicitThis(call.isImplicitThis());
                visitMethodCallExpression(subcall);
                // inferred type should be a list of what sub-call returns
                storeType(call, extension.buildListType(getType(subcall)));
                storeTargetMethod(call, subcall.getNodeMetaData(DIRECT_METHOD_CALL_TARGET));
                call.putNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER, subcall.getNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER));
            }
            typeCheckingContext.popEnclosingMethodCall();
            return;
        }

        Expression callArguments = call.getArguments();
        ArgumentListExpression argumentList = InvocationWriter.makeArgumentList(callArguments);

        // visit functional arguments *after* target method selection
        visitMethodCallArguments(receiver, argumentList, false, null);

        try {
            boolean isThisObjectExpression = isThisExpression(objectExpression);
            ClassNode[] args = getArgumentTypes(argumentList);
            boolean functorsVisited = false;
            if (!isThisObjectExpression && receiver.equals(CLOSURE_TYPE)
                    && (name.equals("call") || name.equals("doCall"))) {
                if (objectExpression instanceof VariableExpression) {
                    Variable variable = findTargetVariable((VariableExpression) objectExpression);
                    if (variable instanceof ASTNode) {
                        Parameter[] parameters = ((ASTNode) variable).getNodeMetaData(CLOSURE_ARGUMENTS);
                        if (parameters != null) {
                            checkForbiddenSpreadArgument(argumentList, parameters);
                            typeCheckClosureCall(callArguments, args, parameters);
                        }
                        ClassNode type = getType((ASTNode) variable);
                        if (type.equals(CLOSURE_TYPE)) { // GROOVY-10098, et al.
                            GenericsType[] genericsTypes = type.getGenericsTypes();
                            if (genericsTypes != null && genericsTypes.length == 1
                                    && genericsTypes[0].getLowerBound() == null) {
                                type = genericsTypes[0].getType();
                                ClassNode[] upperBounds = genericsTypes[0].getUpperBounds();
                                if (genericsTypes[0].isWildcard() && upperBounds != null) {
                                    // Closure<? extends A & B> is the type of a closure that returns an intersection type
                                    type = upperBounds.length == 1 ? upperBounds[0] : newIntersectionTypeClassNode(Arrays.asList(upperBounds));
                                }
                            } else {
                                type = OBJECT_TYPE;
                            }
                        }
                        if (type != null) {
                            storeType(call, type);
                        }
                    }
                } else if (objectExpression instanceof ClosureExpression) {
                    // we can get actual parameters directly
                    Parameter[] parameters = ((ClosureExpression) objectExpression).getParameters();
                    if (parameters != null) {
                        typeCheckClosureCall(callArguments, args, parameters);
                    }
                    ClassNode type = getInferredReturnType(objectExpression);
                    if (type != null) {
                        storeType(call, type);
                    }
                }

                List<Expression> list = argumentList.getExpressions();
                int nArgs = list.stream().noneMatch(e -> e instanceof SpreadExpression) ? list.size() : Integer.MAX_VALUE;
                storeTargetMethod(call, nArgs == 0 ? CLOSURE_CALL_NO_ARG : nArgs == 1 ? CLOSURE_CALL_ONE_ARG : CLOSURE_CALL_VARGS);
            } else {
                List<MethodNode> mn = null;
                Receiver<String> chosenReceiver = null;
                // GROOVY-11386:
                if (isThisObjectExpression && call.isImplicitThis()
                    && typeCheckingContext.getEnclosingClosure() != null
                    && !(isNativeLambda(typeCheckingContext.getEnclosingClosure()) && hasReceiverMethod(objectExpression, name, args)) // GROOVY-12668
                    && !name.equals("call") && !name.equals("doCall")) { // GROOVY-9662
                    DelegationMetadata dmd = typeCheckingContext.delegationMetadata;
                    int strategy = dmd != null ? dmd.getStrategy() : Closure.OWNER_FIRST;
                    // GROOVY-12662: select the closure method by argument types; without a match the
                    // call goes to the delegate or owner, as at run time
                    if (strategy == Closure.DELEGATE_ONLY && CLOSURE_DELEGATE_ONLY_METHODS.contains(name)) {
                        mn = Collections.emptyList();
                    } else {
                        mn = chooseBestMethod(CLOSURE_TYPE, CLOSURE_TYPE.getMethods(name), args);
                    }
                    if (strategy != Closure.TO_SELF) {
                        // a method of Object is looked up on the delegate or owner, as at run time;
                        // an owner that is a closure passes it on in the same way
                        mn.removeIf(m -> isObjectType(m.getDeclaringClass()));
                    }
                    if (!mn.isEmpty()) {
                        receiver = CLOSURE_TYPE.getPlainNodeReference();
                        if (strategy == Closure.TO_SELF && mn.stream().anyMatch(m -> isObjectType(m.getDeclaringClass()))) {
                            objectExpression.putNodeMetaData(INFERRED_TYPE, receiver); // tells the static compiler to call it on the closure
                        } else {
                            objectExpression.removeNodeMetaData(INFERRED_TYPE);
                        }
                    }
                }
                if (mn == null || mn.isEmpty()) {
                    // method call receivers are:
                    //   - closure delegate(s) or owner(s) and trait self type(s)
                    //   - the actual receiver as found in the method call expression
                    //   - any of the potential receivers found in the instanceof temporary table
                    // in that order
                    List<Receiver<String>> receivers = new ArrayList<>();
                    List<Receiver<String>> owners = makeOwnerList(objectExpression);
                    addReceivers(receivers, owners, call.isImplicitThis());
                    if (call.isImplicitThis() && isStaticDispatchScope() && removeReceiversBeyondNativeLambda(receivers, name, args)) {
                        // the closure may not have let the call reach the enclosing instance
                        for (Receiver<String> owner : owners) {
                            if (receivers.stream().map(Receiver::getType).noneMatch(owner.getType()::equals)) receivers.add(owner);
                        }
                    }

                    MethodNode first = null;
                    for (Receiver<String> currentReceiver : receivers) {
                        ClassNode receiverType = currentReceiver.getType();
                        if (isClassType(receiverType)) receiverType = receiverType.getPlainNodeReference();
                        staticOnlyReceiver = !currentReceiver.isObject(); // a static receiver can use only static methods, also of the outer classes
                        mn = findMethodThrough(objectExpression, receiverType, name, args);
                        if (!mn.isEmpty()) {
                            first = mn.get(0); // capture for error reporting
                            chosenReceiver = currentReceiver;
                            // GROOVY-10819, GROOVY-10820, GROOVY-11393, et al.:
                            // for a static receiver, only static methods are compatible
                            mn = allowStaticAccessToMember(mn, !currentReceiver.isObject());
                            if (!mn.isEmpty()) {
                                break;
                            }
                        }
                    }
                    // GROOVY-12115: @ClassTag - under static checking, synthesize compiler-supplied
                    // Class<X> token argument(s) from the receiver's type argument(s) at their declared
                    // positions, then retry selection. When nothing matched this is additive (supplying
                    // an otherwise-mandatory token, e.g. for asChecked); when a token-less overload
                    // already matched, injecting *preempts* it (e.g. the lenient withDefault superseded
                    // by the key-checked one) - gated by the API author's declared intent (preempt=true),
                    // contained to the incumbent's owner, and vetoable via the configured selectors.
                    // Matching is a pure computation; the call is only rewritten once the retried
                    // selection binds a method on the matched receiver, so a failed match leaves the
                    // call - and its error reporting - exactly as written.
                    if (mn.isEmpty() || ClassTagSupport.isPreemptionPossible(this)) {
                        ClassTagSupport.ClassTagMatch tagged;
                        ClassNode previousDeclaredType = declaredReceiverType;
                        boolean previousInstanceReceiver = instanceReceiver;
                        declaredReceiverType = getDeclaredReceiverType(objectExpression); // candidates as findMethod sees them
                        instanceReceiver = isInstanceReceiver(objectExpression);
                        try {
                            tagged = mn.isEmpty()
                                ? ClassTagSupport.matchAdditive(this, receivers, name, args)
                                : ClassTagSupport.matchPreemption(this, chosenReceiver, mn, name, args);
                        } finally {
                            declaredReceiverType = previousDeclaredType;
                            instanceReceiver = previousInstanceReceiver;
                        }
                        if (tagged != null) {
                            ClassNode[] taggedArgs = tagged.expandArgumentTypes(args);
                            ClassNode taggedReceiverType = tagged.receiver.getType();
                            if (isClassType(taggedReceiverType)) taggedReceiverType = taggedReceiverType.getPlainNodeReference();
                            List<MethodNode> taggedMn = findMethodThrough(objectExpression, taggedReceiverType, name, taggedArgs);
                            // the tagged overload must accept the call with its generics, else the call stays as written
                            taggedMn.removeIf(taggedMethod -> !typeCheckMethodsWithGenerics(tagged.receiver.getType(), taggedArgs, taggedMethod));
                            if (!taggedMn.isEmpty()) {
                                MethodNode taggedFirst = taggedMn.get(0);
                                taggedMn = allowStaticAccessToMember(taggedMn, !tagged.receiver.isObject());
                                if (!taggedMn.isEmpty()) {
                                    tagged.rewriteArguments(argumentList); // commit the synthesised tokens
                                    args = taggedArgs;
                                    mn = taggedMn;
                                    first = taggedFirst;
                                    chosenReceiver = tagged.receiver;
                                }
                            }
                        }
                    }
                    if (mn.isEmpty() && !name.equals("call")) {
                        // GROOVY-5705, GROOVY-5881, GROOVY-6324, GROOVY-11366: closure property
                        var property = propX(objectExpression, call.getMethod(), call.isSafe());
                        property.setImplicitThis(call.isImplicitThis());
                        if (existsProperty(property, true)
                                && getType(property).equals(CLOSURE_TYPE)) {
                            chosenReceiver = Receiver.make(getType(property));
                            if (isStaticPropertyOfTraitSelf(property)) {
                                // the static accessor of the trait would read the property of the trait, not of the
                                // class the trait is applied to, which $self or $static$self is at run time
                                property.putNodeMetaData(DYNAMIC_RESOLUTION, CLOSURE_TYPE);
                            }
                            call.putNodeMetaData("callable property", property);
                            List<Expression> list = argumentList.getExpressions();
                            int nArgs = list.stream().noneMatch(e -> e instanceof SpreadExpression) ? list.size() : -1;
                            mn = List.of(nArgs == 0 ? CLOSURE_CALL_NO_ARG : nArgs == 1 ? CLOSURE_CALL_ONE_ARG : CLOSURE_CALL_VARGS);
                        }
                    }
                    if (mn.isEmpty()) {
                        mn = resolveCopyWithBlockModify(call, name, argumentList); // GROOVY-12713
                    }
                    if (mn.isEmpty()) {
                        mn = extension.handleMissingMethod(receiver, name, argumentList, args, call);
                        if (mn == null || mn.isEmpty()) {
                            if (first != null) mn = List.of(first); // instance method
                            else addNoMatchingMethodError(receiver, name, args, call);
                        }
                    }
                }
                if (!mn.isEmpty()) {
                    if (areCategoryMethodCalls(mn, name, args)) addCategoryMethodCallError(call);

                    {
                        ClassNode obj = chosenReceiver != null ? chosenReceiver.getType() : null;
                        if (mn.size() > 1 && obj instanceof UnionTypeClassNode) { // GROOVY-8965: support duck-typing using dynamic resolution
                            ClassNode returnType = mn.stream().map(MethodNode::getReturnType).reduce(WideningCategories::lowestUpperBound).get();
                            call.putNodeMetaData(DYNAMIC_RESOLUTION, returnType);

                            MethodNode tmp = new MethodNode(name, 0, returnType, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, null);
                            tmp.setDeclaringClass(obj); // for storeTargetMethod
                            mn = Collections.singletonList(tmp);
                        } else {
                            mn = disambiguateMethods(mn, obj, args, call);
                        }
                    }
                    if (mn.size() == 1 && mn.get(0) instanceof ExtensionMethodNode && chosenReceiver != null
                            && isSuperExpression(objectExpression)) { // GROOVY-12470: super.m() invokes the superclass method
                        List<MethodNode> superMethods = new ArrayList<>(findMethodsWithGenerated(chosenReceiver.getType(), name));
                        superMethods.removeIf(MethodNode::isAbstract);
                        superMethods = chooseBestMethod(chosenReceiver.getType(),
                                filterMethodsByVisibility(superMethods, typeCheckingContext.getEnclosingClassNode()), args);
                        if (superMethods.size() == 1) mn = superMethods;
                    }

out:                if (mn.size() != 1) {
                        addAmbiguousErrorMessage(mn, name, args, call);
                    } else {
                        MethodNode targetMethod = mn.get(0);
                        // note second pass to differentiate from extension that sets type
                        boolean mergeType = (call.getNodeMetaData(INFERRED_TYPE) != null);
                        storeTargetMethod(call, targetMethod); // trigger onMethodSelection
                        if (call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET) != targetMethod) {
                            break out; // type-checking script intervention
                        }
                        ClassNode declaringClass = targetMethod.getDeclaringClass();
                        if (chosenReceiver == null) {
                            chosenReceiver = Receiver.make(declaringClass.getPlainNodeReference());
                        }
                        // GROOVY-12484: the qualifying type must be accessible (JLS 6.6.1); the method's
                        // own modifiers do not help when the class reference itself cannot be resolved
                        if (objectExpression instanceof ClassExpression && !isClassType(chosenReceiver.getType())
                                && !hasAccessToClass(typeCheckingContext.getEnclosingClassNode(), chosenReceiver.getType())) {
                            addStaticTypeError("Cannot access method: " + name + " of class: " + prettyPrintTypeName(chosenReceiver.getType())
                                    + " from class: " + prettyPrintTypeName(typeCheckingContext.getEnclosingClassNode()), call.getMethod());
                        }
                        if (!targetMethod.isStatic() && !(isClassType(declaringClass) || isObjectType(declaringClass)) // GROOVY-10939: Class or Object
                                && !chosenReceiver.isObject() && !Boolean.TRUE.equals(call.getNodeMetaData(DYNAMIC_RESOLUTION))) {
                            addStaticTypeError("Non-static method " + prettyPrintTypeName(declaringClass) + "#" + targetMethod.getName() + " cannot be called from static context", call);
                        } else if ((chosenReceiver.getType().isInterface() || targetMethod.isAbstract()) && isSuperExpression(objectExpression)) { // GROOVY-8299, GROOVY-10341
                            String target = toMethodParametersString(targetMethod.getName(), extractTypesFromParameters(targetMethod.getParameters()));
                            if (targetMethod.isDefault() || Traits.hasDefaultImplementation(targetMethod)) { // GROOVY-10494
                                if (objectExpression instanceof VariableExpression)
                                  addStaticTypeError("Default method " + target + " requires qualified super", call);
                            } else {
                                addStaticTypeError("Abstract method " + target + " cannot be called directly", call);
                            }
                        }

                        visitMethodCallArguments(chosenReceiver.getType(), argumentList, true, targetMethod); functorsVisited = true;

                        ClassNode returnType = getCallReturnType(targetMethod, objectExpression instanceof ClassExpression
                                || (isThisObjectExpression && typeCheckingContext.isInStaticContext)); // "this" is the class
                        // GROOVY-5470, GROOVY-6091, GROOVY-9604, GROOVY-11399:
                        if (isThisObjectExpression && call.isImplicitThis() && typeCheckingContext.getEnclosingClosure() != null
                                && (targetMethod == GET_DELEGATE || targetMethod == GET_OWNER || targetMethod == GET_THISOBJECT)) {
                            switch (name) {
                              case "getDelegate":
                                var dm = getDelegationMetadata(typeCheckingContext.getEnclosingClosure().getClosureExpression());
                                if (dm != null) {
                                    returnType = dm.getType();
                                    break;
                                }
                                // falls through
                              case "getOwner":
                                if (hasClosureOwner()) {
                                    returnType = CLOSURE_TYPE.getPlainNodeReference();
                                    break;
                                }
                                // falls through
                              case "getThisObject":
                                returnType = makeThisObject();
                            }
                        } else if (returnType.isGenericsPlaceHolder() || isUsingGenericsOrIsArrayUsingGenerics(returnType)) {
                            ClassNode irtg = inferReturnTypeGenerics(chosenReceiver.getType(), targetMethod, callArguments, call.getGenericsTypes());
                            if (irtg != null && (returnType.isGenericsPlaceHolder() || implementsInterfaceOrIsSubclassOf(irtg, returnType)))
                                returnType = irtg;
                        }
                        // GROOVY-7106, GROOVY-7274, GROOVY-8909, GROOVY-8961, GROOVY-9734, GROOVY-9844, GROOVY-9915, et al.
                        Parameter[] parameters = targetMethod.getParameters();
                        if (chosenReceiver.getType().getGenericsTypes() != null && !targetMethod.isStatic() && !(targetMethod instanceof ExtensionMethodNode)) {
                            Map<GenericsTypeName, GenericsType> context = extractPlaceHoldersVisibleToDeclaration(chosenReceiver.getType(), targetMethod, argumentList);
                            parameters = Arrays.stream(parameters).map(p -> new Parameter(applyGenericsContext(context, p.getType()), p.getName())).toArray(Parameter[]::new);
                        }
                        resolvePlaceholdersFromImplicitTypeHints(args, argumentList, parameters);

                        if (typeCheckMethodsWithGenericsOrFail(chosenReceiver.getType(), args, targetMethod, call)) {
                            // the chosen method is supposed to be a call on delegate, owner, or thisObject
                            // so store the delegation information for the static compiler
                            storeReceiverData(call, chosenReceiver);
                            call.putNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER, // not kept from an earlier visit
                                    isMethodOfEnclosingInstanceOfReceiver(targetMethod, objectExpression, chosenReceiver.getType()) ? chosenReceiver.getType() : null);

                            receiver = chosenReceiver.getType();
                            if (mergeType || call.getNodeMetaData(INFERRED_TYPE) == null)
                                storeType(call, adjustWithTraits(targetMethod, receiver, args, returnType));

                            if (objectExpression instanceof VariableExpression variable && variable.isClosureSharedVariable()) {
                                // if the object expression is a closure shared variable we will have to perform a second pass
                                typeCheckingContext.secondPassExpressions.add(new SecondPassExpression<>(call, args, getDeclaredReceiverType(variable), typeCheckingContext.getEnclosingClassNode()));
                            }
                        } else {
                            call.removeNodeMetaData(DIRECT_METHOD_CALL_TARGET);
                        }
                    }
                }
            }
            // adjust typing for explicit math methods which have special handling; operator variants handled elsewhere
            if (args.length == 1 && isNumberType(args[0]) && isNumberType(receiver) && NUMBER_OPS.containsKey(name)) {
                ClassNode resultType = getMathResultType(NUMBER_OPS.get(name), receiver, args[0], name);
                if (resultType != null) {
                    storeType(call, resultType);
                }
            }

            // type-checking extension may have changed or cleared target method
            MethodNode target = call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
            if (!functorsVisited) {
                visitMethodCallArguments(receiver, argumentList, true, target);
            }
            if (target != null) { Parameter[] params = target.getParameters();
                checkClosureMetadata(argumentList.getExpressions(), params);
                checkForbiddenSpreadArgument(argumentList, params);
            } else {
                checkForbiddenSpreadArgument(argumentList);
            }
        } finally {
            typeCheckingContext.popEnclosingMethodCall();
            extension.afterMethodCall(call);
        }
    }

    private void checkClosureMetadata(final List<Expression> arguments, final Parameter[] parameters) {
        // TODO: Check additional delegation metadata like type (see checkClosureWithDelegatesTo).
        for (int i = 0, n = Math.min(arguments.size(), parameters.length); i < n; i += 1) {
            Expression argument = arguments.get(i);
            ClassNode aType = getType(argument), pType = parameters[i].getType();
            // GROOVY-7996: check delegation metadata of closure parameter used as method call argument
            if (CLOSURE_TYPE.equals(aType) && CLOSURE_TYPE.equals(pType) && argument instanceof VariableExpression && ((VariableExpression) argument).getAccessedVariable() instanceof Parameter) {
                int incomingStrategy = getResolveStrategy((Parameter) ((VariableExpression) argument).getAccessedVariable());
                int outgoingStrategy = getResolveStrategy(parameters[i]);
                if (incomingStrategy != outgoingStrategy) {
                    addStaticTypeError("Closure parameter with resolve strategy " + getResolveStrategyName(incomingStrategy) + " passed to method with resolve strategy " + getResolveStrategyName(outgoingStrategy), argument);
                }
            }
        }
    }

    private int getResolveStrategy(final Parameter parameter) {
        List<AnnotationNode> annotations = parameter.getAnnotations(DELEGATES_TO);
        if (annotations != null && !annotations.isEmpty()) {
            Expression strategy = annotations.get(0).getMember("strategy");
            if (strategy != null) {
                return (Integer) evaluateExpression(castX(Integer_TYPE, strategy), getSourceUnit().getConfiguration(), getSourceUnit().getClassLoader());
            }
        }
        return Closure.OWNER_FIRST;
    }

    /**
     * A special method handling the "withTraits" call for which the type checker
     * knows more than what the type signature is able to tell. If "withTraits"
     * is detected, then a new class node is created representing the receiver
     * type interfaces and the trait interface(s).
     *
     * @param directMethodCallCandidate a method selected by the type checker
     * @param receiver                  the receiver of the method call
     * @param argumentTypes             the argument types of the method call
     * @param returnType                the return type as inferred by the type checker
     * @return proxy return type if the selected method is {@link DefaultGroovyMethods#withTraits(Object, Class[]) withTraits}
     */
    private static ClassNode adjustWithTraits(final MethodNode directMethodCallCandidate, final ClassNode receiver, final ClassNode[] argumentTypes, final ClassNode returnType) {
        if ("withTraits".equals(directMethodCallCandidate.getName()) && isDefaultExtension(directMethodCallCandidate)) {
            List<ClassNode> interfaces = new ArrayList<>(Arrays.asList(receiver.getInterfaces()));
            for (ClassNode argumentType : argumentTypes) {
                if (isClassClassNodeWrappingConcreteType(argumentType)) {
                    argumentType = argumentType.getGenericsTypes()[0].getType();
                }
                if (argumentType.isInterface()) {
                    interfaces.add(argumentType);
                }
            }
            return new WideningCategories.LowestUpperBoundClassNode("ProxyOf$" + receiver.getNameWithoutPackage(), OBJECT_TYPE, interfaces.toArray(ClassNode.EMPTY_ARRAY));
        }
        return returnType;
    }

    /**
     * In the case of a <em>Object.with { ... }</em> call, this method is supposed to retrieve
     * the inferred closure return type.
     *
     * @param callArguments the argument list from the <em>Object#with(Closure)</em> call, i.e. a single closure expression
     * @return the inferred closure return type or <em>null</em>
     */
    protected ClassNode getInferredReturnTypeFromWithClosureArgument(final Expression callArguments) {
        if (!(callArguments instanceof ArgumentListExpression argList)) return null;

        ClosureExpression closure = (ClosureExpression) argList.getExpression(0);

        visitClosureExpression(closure);

        return getInferredReturnType(closure);
    }

    /**
     * Given an object expression (a message receiver expression), generate list
     * of possible types.
     *
     * @param objectExpression the message receiver
     * @return types and qualifiers of the receiver
     */
    protected List<Receiver<String>> makeOwnerList(final Expression objectExpression) {
        ClassNode receiver = getType(objectExpression);
        List<Receiver<String>> owners = new ArrayList<>();
        if (typeCheckingContext.delegationMetadata != null
                && /*isNested:*/typeCheckingContext.delegationMetadata.getParent() != null
                && objectExpression instanceof VariableExpression v && v.getName().equals("owner")) {
            owners.add(new Receiver<>(receiver, "owner")); // if nested, Closure is the first owner
            List<Receiver<String>> thisType = new ArrayList<>(2); // and the enclosing class is the
            addDelegateReceiver(thisType, makeThis(), null);      // end of the closure owner chain
            addReceivers(owners, thisType, typeCheckingContext.delegationMetadata.getParent(), "owner.");
        } else {
            List<ClassNode> temporaryTypes = getTemporaryTypesForExpression(objectExpression);
            temporaryTypes.removeIf(t -> receiver.isDerivedFrom(t) || receiver.implementsInterface(t));
            if (!temporaryTypes.isEmpty()) { // GROOVY-8965, GROOVY-10180, GROOVY-10668, et al.
                owners.add(Receiver.make(newIntersectionTypeClassNode(temporaryTypes)));
            }
            if (isClassClassNodeWrappingConcreteType(receiver)) {
                ClassNode staticType = receiver.getGenericsTypes()[0].getType();
                owners.add(new Receiver<>(staticType, false, null)); // Type from Class<Type>
                addTraitType(staticType, owners); // T in Class<T$Trait$Helper>
                owners.add(Receiver.make(receiver)); // Class<Type>
            } else {
                addBoundType(receiver, owners);
                addSelfTypes(receiver, owners);
                addTraitType(receiver, owners);
                if (isSuperExpression(objectExpression)) { // GROOVY-9909: super.defaultMethod()
                    for (ClassNode in : typeCheckingContext.getEnclosingClassNode().getInterfaces()) {
                        if (!receiver.implementsInterface(in)) owners.add(Receiver.make(in));
                    }
                }
            }
        }
        return owners;
    }

    private static void addBoundType(final ClassNode receiver, final List<Receiver<String>> owners) {
        if (!receiver.isGenericsPlaceHolder() || receiver.getGenericsTypes() == null) {
            owners.add(Receiver.make(receiver));
            return;
        }

        GenericsType gt = receiver.getGenericsTypes()[0];
        if (gt.getLowerBound() == null && gt.getUpperBounds() != null) {
            for (ClassNode cn : gt.getUpperBounds()) { // T extends C & I
                addBoundType(cn, owners);
                addSelfTypes(cn, owners);
            }
        } else {
            ClassNode cn = gt.getType().redirect(); // GROOVY-10846
            owners.add(Receiver.make(cn)); // T or T super Type
        }
    }

    private static void addSelfTypes(final ClassNode receiver, final List<Receiver<String>> owners) {
        for (ClassNode selfType : Traits.collectSelfTypes(receiver, new LinkedHashSet<>())) {
            owners.add(Receiver.make(selfType));
        }
    }

    /**
     * Indicates whether {@code type} is a trait's helper class, where trait code is moved
     * before static type checking.
     */
    private static boolean isTraitHelper(final ClassNode type) {
        return Traits.isTrait(type.getOuterClass()) && type.getName().endsWith("$Helper");
    }

    /**
     * Indicates whether the property is accessed through the receiver of trait code: implicit
     * {@code this}, or the trait helper's {@code $self} or {@code $static$self} parameter.
     */
    private static boolean hasTraitCodeReceiver(final PropertyExpression pexp) {
        return pexp.isImplicitThis() || (pexp.getObjectExpression() instanceof VariableExpression ve && ve.getAccessedVariable() instanceof Parameter
                && (Traits.THIS_OBJECT.equals(ve.getName()) || Traits.STATIC_THIS_OBJECT.equals(ve.getName())));
    }

    private static void addTraitType(final ClassNode receiver, final List<Receiver<String>> owners) {
        if (isTraitHelper(receiver)) {
            ClassNode traitType = receiver.getOuterClass();
            owners.add(Receiver.make(traitType));
            addSelfTypes(traitType, owners);
        }
    }

    private   void checkForbiddenSpreadArgument(final ArgumentListExpression arguments, final Parameter[] parameters) {
        if (!isVargs(parameters)) {
            checkForbiddenSpreadArgument(arguments);
        } else { // GROOVY-10597: allow spread for the ... param
            List<Expression> list = arguments.getExpressions();
            list = list.subList(0, Math.min(parameters.length - 1, list.size())); // GROOVY-11448
            checkForbiddenSpreadArgument(args(list));
        }
    }

    /**
     * Rejects spread arguments where no target signature is available.
     */
    protected void checkForbiddenSpreadArgument(final ArgumentListExpression arguments) {
        for (Expression argument : arguments) {
            if (argument instanceof SpreadExpression) {
                addStaticTypeError("The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time", argument);
            }
        }
    }

    /**
     * Stores the selected target method on the call expression.
     */
    protected void storeTargetMethod(final Expression call, final MethodNode target) {
        if (target == null) {
            call.removeNodeMetaData(DIRECT_METHOD_CALL_TARGET); return;
        }
        call.putNodeMetaData(DIRECT_METHOD_CALL_TARGET,target);

        checkInterfaceStaticCall(call, target);
        checkOrMarkPrivateAccess(call, target);
        checkSuperCallFromClosure(call, target);
        extension.onMethodSelection(call, target);
    }

    private void checkInterfaceStaticCall(final Expression call, final MethodNode target) {
        if (target instanceof ExtensionMethodNode) return;
        ClassNode declaringClass = target.getDeclaringClass();
        if (declaringClass.isInterface() && target.isStatic()) {
            // an unqualified call in the interface itself, also in a closure there, as in a method of the interface
            if (call instanceof MethodCallExpression mce && mce.isImplicitThis()
                    && declaringClass.equals(typeCheckingContext.getEnclosingClassNode())) {
                return;
            }
            Expression objectExpression = getObjectExpression(call);
            if (objectExpression != null && !(Traits.isTrait(declaringClass) && isTraitReceiver(objectExpression))) { ClassNode type = getType(objectExpression);
                if (!isClassClassNodeWrappingConcreteType(type) || !type.getGenericsTypes()[0].getType().equals(declaringClass)) {
                    addStaticTypeError("static method of interface " + prettyPrintTypeName(declaringClass) + " can only be accessed with class qualifier", call);
                }
            }
        }
    }

    /**
     * Indicates whether the expression is the "$self" or "$static$self" parameter
     * of a trait helper method, which stands for the implementing instance or class
     * ("this.name" in trait code).
     */
    private static boolean isTraitReceiver(final Expression expression) { // GROOVY-12596
        if (expression instanceof VariableExpression vexp) {
            if (isTraitSelf(vexp) != null) return true;
            if (Traits.STATIC_THIS_OBJECT.equals(vexp.getName()) && vexp.getAccessedVariable() instanceof Parameter parameter) {
                ClassNode type = parameter.getType();
                return isClassClassNodeWrappingConcreteType(type) && Traits.isTrait(type.getGenericsTypes()[0].getType());
            }
        }
        return false;
    }

    private void checkSuperCallFromClosure(final Expression call, final MethodNode target) {
        if (target.isStatic()) return; // no helper: invokestatic works from any class
        Expression objectExpression = getObjectExpression(call);
        ClassNode current = null;
        if (isOuterSuperExpression(objectExpression)) { // "Outer.super.name()": call through Outer's super$ helper
            current = ((PropertyExpression) objectExpression).getObjectExpression().getType().redirect();
        } else if (isSuperExpression(objectExpression) && typeCheckingContext.getEnclosingClosure() != null) {
            current = typeCheckingContext.getEnclosingClassNode();
        }
        if (current != null) {
            current.getNodeMetaData(SUPER_MOP_METHOD_REQUIRED, x -> new LinkedList<>()).add(target);
            call.putNodeMetaData(SUPER_MOP_METHOD_REQUIRED, current);
        }
    }

    private static Expression getObjectExpression(final Expression expression) {
        if (expression instanceof MethodCallExpression) {
            return ((MethodCallExpression) expression).getObjectExpression();
        }
        if (expression instanceof PropertyExpression) {
            return ((PropertyExpression) expression).getObjectExpression();
        }
        /*if (expression instanceof MethodPointerExpression) {
            return ((MethodPointerExpression) expression).getExpression();
        }*/
        return null;
    }

    /**
     * Validates closure calls against the signatures implied by the closure parameters.
     */
    protected void typeCheckClosureCall(final Expression arguments, final ClassNode[] argumentTypes, final Parameter[] parameters) {
        int nArguments = argumentTypes.length;
        List<ClassNode[]> signatures = new LinkedList<>();
        signatures.add(extractTypesFromParameters(parameters));

        var n = Arrays.stream(parameters).filter(Parameter::hasInitialExpression).count();
        for (int i = 1; i <= n; i += 1) { // drop parameters with value from right to left
            ClassNode[] signature = new ClassNode[parameters.length - i];
            int j = 1, index = 0;
            for (Parameter parameter : parameters) {
                if (j > n - i && parameter.hasInitialExpression()) {
                    // skip parameter with default argument
                } else {
                    signature[index++] = parameter.getType();
                }
                if (parameter.hasInitialExpression()) j += 1;
            }
            signatures.add(signature);
        }

        for (var it = signatures.listIterator(); it.hasNext(); ) { var signature = it.next();
            if (asBoolean(signature) && last(signature).isArray()) {
                int vaIndex = signature.length - 1;
                if (vaIndex == nArguments) { // empty array
                    it.add(Arrays.copyOf(signature, nArguments));
                } else if (vaIndex < nArguments) { // spread arg(s)?
                    var subType = last(signature).getComponentType();
                    signature = Arrays.copyOf(signature, nArguments);
                    Arrays.fill(signature, vaIndex, nArguments, subType);
                    it.add(signature);
                }
            }
        }

        ClassNode[] firstMatch = null;

trying: for (ClassNode[] signature : signatures) {
            if (nArguments == signature.length) {
                if (firstMatch == null)
                    firstMatch = signature;
                for (int i = 0; i < nArguments; i += 1) {
                    if (!isAssignableTo(argumentTypes[i], signature[i])) {
                        continue trying;
                    }
                }
                return; // arguments match
            }
        }

        String actual = formatArgumentList(argumentTypes);
        String expect = formatArgumentList(firstMatch != null ? firstMatch : signatures.get(0));
        addStaticTypeError("Cannot call closure that accepts " + expect + " with " + actual, arguments);
    }

    /** {@inheritDoc} */
    @Override
    public void visitIfElse(final IfStatement ifElse) {
        Map<VariableExpression, List<ClassNode>> oldTracker = pushAssignmentTracking();
        try {
            Statement thenPath = ifElse.getIfBlock(), elsePath = ifElse.getElseBlock();

            // create a new scope for instanceof testing
            typeCheckingContext.pushTemporaryTypeInfo();
            visitStatement(ifElse);
            ifElse.getBooleanExpression().visit(this);

            var tti = Map.copyOf(typeCheckingContext.temporaryIfBranchTypeInformation.peek()); // GROOVY-11864

            thenPath.visit(this);

            typeCheckingContext.temporaryIfBranchTypeInformation.pop();
            // GROOVY-6099: isolate assignment tracking
            restoreTypeBeforeConditional();

            // GROOVY-6429: reverse instanceof tracking
            typeCheckingContext.pushTemporaryTypeInfo();
            // GROOVY-11983: only invert when the boolean's falsity pins down each instanceof
            boolean canInvert = canInvertNarrowingForElseBranch(ifElse.getBooleanExpression());
            if (canInvert) tti.forEach(this::putNotInstanceOfTypeInfo);

            elsePath.visit(this);

            typeCheckingContext.popTemporaryTypeInfo();
            // GROOVY-8523: propagate tracking to outer scope; keep simple for now
            if (canInvert && elsePath.isEmpty() && !GeneralUtils.maybeFallsThrough(thenPath)) {
                tti.forEach(this::putNotInstanceOfTypeInfo);
            }
        } finally {
            popAssignmentTracking(oldTracker);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitSwitch(final SwitchStatement statement) {
        typeCheckingContext.pushEnclosingSwitchStatement(statement);
        try {
            Map<VariableExpression, List<ClassNode>> oldTracker = pushAssignmentTracking();
            try {
                super.visitSwitch(statement);
                checkSwitchDuplicateLabels(statement.getExpression(), statement.getCaseStatements());
            } finally {
                popAssignmentTracking(oldTracker);
            }
            // resolved where a switch expression resolves its own labels, outside
            // the tracking block, so that the two positions see the same types
            typeCheckSwitchIsCase(statement.getExpression(), statement.getCaseStatements(), false);
            PatternCoverage coverage = checkPatternSwitchLabels(statement.getExpression(), statement.getCaseStatements());
            // JEP 441: a switch statement has to be exhaustive only when it uses a
            // pattern label. Constant and class-literal labels never demand a
            // default, so every switch statement written before patterns existed
            // keeps compiling; a class literal can still help satisfy the check
            // once a pattern has triggered it.
            if (statement.getCaseStatements().stream().anyMatch(cs -> isPatternArm(cs))) {
                checkSwitchExhaustiveness(statement, statement.getExpression(), statement.getCaseStatements(),
                        statement.getDefaultStatement(), coverage, "statement");
            }
        } finally {
            typeCheckingContext.popTemporaryTypeInfo();
            typeCheckingContext.popEnclosingSwitchStatement();
            forgetSubjectVariable(statement);
        }
    }

    /**
     * Type-checks a switch expression: visits the selector and each arm, selects
     * an {@code isCase} target for non-intrinsic arms, unifies the yielded types
     * (JEP 361 poly expression), and reports a non-exhaustive switch when the
     * selector type is statically known.
     *
     * @since 6.0.0
     */
    @Override
    public void visitSwitchExpression(final SwitchExpression expression) {
        typeCheckingContext.pushEnclosingSwitchExpression(expression);
        try {
            Map<VariableExpression, List<ClassNode>> oldTracker = pushAssignmentTracking();
            try {
                super.visitSwitchExpression(expression);
            } finally {
                popAssignmentTracking(oldTracker);
            }

            List<ClassNode> yieldTypes = typeCheckingContext.getEnclosingSwitchExpressionYieldTypes();
            ClassNode resultType;
            if (yieldTypes.isEmpty()) {
                resultType = OBJECT_TYPE;
            } else {
                resultType = yieldTypes.get(0);
                for (int i = 1; i < yieldTypes.size(); i += 1) {
                    resultType = lowestUpperBound(resultType, yieldTypes.get(i));
                }
                resultType = wrapTypeIfNecessary(checkForTargetType(expression, resultType));
            }
            storeType(expression, resultType);
            expression.setType(resultType);

            typeCheckSwitchIsCase(expression.getExpression(), expression.getCaseStatements(), true);
            checkSwitchDuplicateLabels(expression.getExpression(), expression.getCaseStatements());
            PatternCoverage coverage = checkPatternSwitchLabels(expression.getExpression(), expression.getCaseStatements());
            checkSwitchExhaustiveness(expression, expression.getExpression(), expression.getCaseStatements(),
                    expression.getDefaultStatement(), coverage, "expression");
        } finally {
            typeCheckingContext.popTemporaryTypeInfo();
            typeCheckingContext.popEnclosingSwitchExpression();
            forgetSubjectVariable(expression);
        }
    }

    /**
     * Resolves {@code isCase} for every non-null label by running method
     * selection on a dummy call. Type-checking extensions, instance methods,
     * DGM and other extensions all see that call. A selected target is stored
     * on the {@link CaseStatement} for {@code writeDirectMethodCall}. Primitive
     * int constant switches skip this: their stack type cannot erase, so
     * tableswitch is guaranteed. Wrapper, String and enum selectors can erase
     * to {@code Object} (list {@code getAt}, etc.).
     * <p>
     * A switch statement resolves its labels the same way, so that the method
     * a label calls does not depend on whether the switch is in statement or
     * expression position (GROOVY-12407). It differs in one respect: a label
     * with no applicable {@code isCase} is an error in a switch expression but
     * keeps the dynamic call in a switch statement, because rejecting it would
     * stop code compiling that has always compiled.
     *
     * @param required whether a missing target is a compilation error
     */
    private void typeCheckSwitchIsCase(final Expression selector,
            final List<CaseStatement> caseStatements, final boolean required) {
        ClassNode selectorType = getType(selector);
        if (isIntegralType(selectorType)
                && isOptimizedIntSwitch(selectorType, caseStatements)) {
            return;
        }
        for (CaseStatement caseStatement : caseStatements) {
            Expression caseValue = caseStatement.getExpression();
            if (isNullConstant(caseValue) || isPatternArm(caseStatement)) { // GEP-19: a pattern arm's label is a boolean test
                continue;
            }
            ClassNode caseType = getType(caseValue);
            VariableExpression dummyReceiver = varX("#case", caseType);
            dummyReceiver.setSourcePosition(caseValue);
            VariableExpression dummySelector = varX("#selector", getWrapper(selectorType));
            dummySelector.setSourcePosition(selector);
            MethodCallExpression call = callX(dummyReceiver, "isCase", args(dummySelector));
            call.setImplicitThis(false);
            call.setSourcePosition(caseValue);
            visitMethodCallExpression(call);
            MethodNode target = call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
            if (target == null) {
                MethodNode enclosing = typeCheckingContext.getEnclosingMethod();
                if (required && (enclosing == null || !isSkipMode(enclosing))) {
                    addNoMatchingMethodError(caseType, "isCase", new ClassNode[]{getWrapper(selectorType)}, caseValue);
                }
                continue;
            }
            caseStatement.putNodeMetaData(DIRECT_METHOD_CALL_TARGET, target);
            Object privateAccess = call.getNodeMetaData(PV_METHODS_ACCESS);
            if (privateAccess != null) {
                caseStatement.putNodeMetaData(PV_METHODS_ACCESS, privateAccess);
            }
        }
    }

    /**
     * Reports a repeated constant case label, in a switch statement as well as
     * a switch expression. Sequential {@code isCase} semantics make the second
     * arm dead code, and the optimized {@code tableswitch}/{@code lookupswitch}
     * forms cannot represent it at all, so it is rejected here, uniformly for
     * type-checked and statically-compiled code (GROOVY-12289, GROOVY-12406).
     * Labels compared are the same ones the optimizers key on: int-family,
     * String and enum constants, plus a {@code ClassExpression} naming a
     * permitted subclass of a native sealed selector; anything else (GStrings,
     * calls, regex or collection labels) cannot be proven duplicated statically
     * and is left to sequential first-match-wins dispatch.
     *
     * @since 6.0.0
     */
    private void checkSwitchDuplicateLabels(final Expression selector, final List<CaseStatement> caseStatements) {
        ClassNode enumType = unwrapEnumType(getType(selector));
        Set<Object> seen = new HashSet<>();
        for (CaseStatement caseStatement : caseStatements) {
            if (isPatternArm(caseStatement)) continue;
            Expression label = caseStatement.getExpression();
            Object key = null;
            if (enumType != null && enumType.isEnum()) {
                String name = enumConstantName(label, enumType);
                // keyed by type and name so an enum constant never collides with
                // a string label of the same spelling (a distinct, legal label)
                if (name != null) key = Map.entry(enumType, name);
            }
            if (key == null) key = intConstant(label);
            if (key == null) key = stringConstant(label);
            if (key == null) key = permittedSubclassLabelKey(selector, label);
            if (key != null && !seen.add(key)) {
                addStaticTypeError("Duplicate case label: " + label.getText(), label);
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void afterSwitchConditionExpressionVisited(final SwitchExpression expression) {
        typeCheckingContext.pushTemporaryTypeInfo();
        Expression conditionExpression = expression.getExpression();
        conditionExpression.putNodeMetaData(TYPE, getType(conditionExpression));
        rememberSubjectVariable(expression, conditionExpression);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void afterSwitchCaseStatementsVisited(final SwitchExpression expression) {
        if (!expression.getDefaultStatement().isEmpty()) {
            Expression selectable = expression.getExpression();
            optInstanceOfTypeInfo(selectable, selectable.getNodeMetaData(TYPE));
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void visitYieldStatement(final YieldStatement statement) {
        super.visitYieldStatement(statement);
        List<ClassNode> yieldTypes = typeCheckingContext.peekEnclosingSwitchExpressionYieldTypes();
        if (yieldTypes != null) {
            yieldTypes.add(getType(statement.getExpression()));
        }
    }

    private Expression selectableOfEnclosingSwitch() {
        return typeCheckingContext.getEnclosingSwitchSelector();
    }

    /**
     * Reports a switch that does not cover every input, for an expression, which
     * must always be exhaustive, and for a statement that carries a pattern label,
     * which must be exhaustive under JEP 441 (GEP-19). A {@code default}, a
     * complete set of enum constants, an unconditional pattern, or type tests
     * covering a sealed hierarchy all satisfy it.
     */
    private void checkSwitchExhaustiveness(final ASTNode node, final Expression selector,
            final List<CaseStatement> caseStatements, final Statement defaultStatement,
            final PatternCoverage coverage, final String kind) {
        if (defaultStatement != null && !defaultStatement.isEmpty()) {
            return;
        }
        ClassNode selectorType = getType(selector);
        boolean exhaustive = selectorType != null && selectorType.isEnum() && coversAllEnumConstants(caseStatements, selectorType);
        // GEP-19: an unconditional pattern, or type tests covering a sealed hierarchy, are exhaustive
        exhaustive = exhaustive || coverage.unconditional() || coversAllPermittedSubclasses(selectorType, coverage.typeTests());
        if (!exhaustive) {
            addError("the switch " + kind + " does not cover all possible input values", node);
        } else if (node instanceof SwitchExpression) {
            // lets the writer tell an added constant or subtype from an ordinary unmatched value
            node.putNodeMetaData(StaticTypesMarker.SWITCH_EXHAUSTIVE, Boolean.TRUE);
        }
    }

    /**
     * True when {@code selectorType} is a closed native sealed hierarchy.
     * Primary class nodes use {@link SealedASTTransformation#wouldBeNativeSealed}
     * so the result does not depend on transform order. Class files use a
     * non-empty permitted-subclass list; {@link ClassNode#isSealed()} is not
     * consulted because emulated sealed types keep a runtime {@code @Sealed}.
     */
    private boolean nativeSealedClosed(final ClassNode selectorType) {
        if (selectorType == null) {
            return false;
        }
        ClassNode node = selectorType.redirect();
        if (node.isPrimaryClassNode()) {
            return SealedASTTransformation.wouldBeNativeSealed(node, getSourceUnit().getConfiguration().getTargetBytecode());
        }
        return !node.getPermittedSubclasses().isEmpty();
    }

    private Object permittedSubclassLabelKey(final Expression selector, final Expression label) {
        if (!(label instanceof ClassExpression classExpression)) {
            return null;
        }
        ClassNode selectorType = getType(selector);
        if (!nativeSealedClosed(selectorType)) {
            return null;
        }
        List<ClassNode> permitted = selectorType.getPermittedSubclasses();
        if (permitted == null || permitted.isEmpty()) {
            return null;
        }
        String labelName = classExpression.getType().redirect().getName();
        for (ClassNode permittedType : permitted) {
            if (permittedType.redirect().getName().equals(labelName)) {
                // Namespaced like enum keys so a type case never collides
                // with a string label of the same spelling.
                return Map.entry(selectorType.redirect(), labelName);
            }
        }
        return null;
    }

    /**
     * True when the type tests of a switch cover every member of the closed
     * native sealed hierarchy rooted at {@code selectorType}. The tests are the
     * class-literal labels and, under GEP-19, the unguarded type patterns. A
     * concrete sealed class needs a test for itself; a permitted subtype that is
     * an abstract sealed class or a sealed interface may instead be covered by
     * tests for its own permitted subtypes.
     */
    private boolean coversAllPermittedSubclasses(final ClassNode selectorType, final List<ClassNode> typeTests) {
        if (!nativeSealedClosed(selectorType)) {
            return false;
        }
        ClassNode sealedType = selectorType.redirect();
        List<ClassNode> permitted = sealedType.getPermittedSubclasses();
        if (permitted == null || permitted.isEmpty()) {
            return false;
        }
        if (!sealedType.isInterface() && !sealedType.isAbstract() && !coveredByTypeTest(sealedType, sealedType, typeTests)) {
            return false;
        }
        for (ClassNode permittedType : permitted) {
            ClassNode member = permittedType.redirect();
            if (!coveredByTypeTest(member, sealedType, typeTests) && !coversAllPermittedSubclasses(member, typeTests)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether one of the type tests covers {@code member}. A type test counts
     * only when it names a member of the sealed hierarchy; unrelated labels
     * (including a mis-resolved Object) stay ordinary isCase.
     */
    private static boolean coveredByTypeTest(final ClassNode member, final ClassNode sealedType, final List<ClassNode> typeTests) {
        for (ClassNode typeTest : typeTests) {
            ClassNode testType = typeTest.redirect();
            if (testType.equals(sealedType) || implementsInterfaceOrIsSubclassOf(testType, sealedType)) {
                if (member.equals(testType) || implementsInterfaceOrIsSubclassOf(member, testType)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The statically known coverage of a switch's labels (GEP-19): the type
     * tests that are unconditional (a type pattern without guard or a class
     * literal label), and whether an unguarded type pattern covers the selector
     * type. A class literal label is an ordinary {@code isCase} test and never
     * makes a switch exhaustive on its own, though it still counts toward the
     * coverage of a sealed hierarchy.
     */
    private record PatternCoverage(List<ClassNode> typeTests, boolean unconditional) {
    }

    /**
     * Checks the pattern arms of a switch (GEP-19): an error for a pattern that
     * cannot match the selector's static type or a record pattern whose arity
     * differs from the record's, and a warning for a pattern dominated by a
     * preceding label. Returns the coverage used for exhaustiveness.
     */
    private PatternCoverage checkPatternSwitchLabels(final Expression selector, final List<CaseStatement> caseStatements) {
        List<ClassNode> typeTests = new ArrayList<>();
        boolean unconditional = false;
        ClassNode selectorType = wrapTypeIfNecessary(getType(selector));
        for (CaseStatement caseStatement : caseStatements) {
            Expression label = caseStatement.getExpression();
            MatchPattern pattern = label instanceof PatternExpression patternLabel ? patternLabel.getPattern() : null;
            boolean guarded = label instanceof PatternExpression patternLabel && patternLabel.hasGuard();
            ClassNode typeTest = pattern != null ? pattern.headType() : null;
            if (typeTest == null && label instanceof ClassExpression) {
                typeTest = label.getType(); // a class literal label has type-test semantics
            }
            if (typeTest == null) {
                if (pattern instanceof ListPattern listPattern) {
                    if (!selectorType.isArray() && provablyDisjoint(selectorType, ITERABLE_TYPE)) {
                        // a list pattern destructures List, array and Iterable values only
                        addStaticTypeError("The list pattern is incompatible with the switch subject type " + prettyPrintTypeName(selectorType), label);
                    } else if (!guarded && listPattern.isUnconditionalFor(selectorType)) {
                        if (!selectorType.isArray()) typeTests.add(ITERABLE_TYPE);
                        unconditional = true;
                    }
                }
                if (pattern instanceof MapPattern && provablyDisjoint(selectorType, MAP_TYPE)) {
                    // a map pattern destructures Map values only
                    addStaticTypeError("The map pattern is incompatible with the switch subject type " + prettyPrintTypeName(selectorType), label);
                }
                continue;
            }
            ClassNode wrappedTest = wrapTypeIfNecessary(typeTest);
            if (pattern != null && provablyDisjoint(selectorType, wrappedTest)) {
                addStaticTypeError("The case pattern type " + prettyPrintTypeName(typeTest) + " is incompatible with the switch subject type " + prettyPrintTypeName(selectorType), label);
                continue;
            }
            if (pattern instanceof RecordPattern recordPattern && recordPattern.isRecord()) {
                int componentCount = typeTest.getRecordComponents().size();
                if (componentCount != recordPattern.components().size()) {
                    addStaticTypeError("The record pattern specifies " + recordPattern.components().size() + " component(s) but " + prettyPrintTypeName(typeTest) + " has " + componentCount, label);
                }
            }
            // a pattern that can fail for a value of its head type (a record pattern
            // with a nested or nullable component, or deconstructed through toList())
            // does not count toward coverage
            if (pattern != null && !pattern.isTotal()) guarded = true;
            for (ClassNode prior : typeTests) {
                if (implementsInterfaceOrIsSubclassOf(wrappedTest, prior)) {
                    addPatternSwitchWarning("The case pattern is dominated by a preceding case label and will never match", label);
                    break;
                }
            }
            if (!guarded) {
                typeTests.add(wrappedTest);
                if (pattern != null && pattern.isUnconditionalFor(selectorType)) unconditional = true;
            }
        }
        return new PatternCoverage(typeTests, unconditional);
    }


    /**
     * The type of a record pattern's record: {@code recordType}, with the type
     * arguments of a raw generic record inferred from the static type of the
     * value it deconstructs (JEP 440), so that {@code Box(var s)} against a
     * {@code Box<String>} binds {@code s} as a {@code String}.
     */
    private static ClassNode inferRecordPatternType(final ClassNode sourceType, final ClassNode recordType) {
        GenericsType[] typeParameters = recordType.redirect().getGenericsTypes();
        if (typeParameters == null || recordType.getGenericsTypes() != null || sourceType == null || !sourceType.isUsingGenerics()) {
            return recordType; // not generic, or explicitly parameterized
        }
        ClassNode genericPatternType = GenericsUtils.makeClassSafeWithGenerics(recordType.redirect(), typeParameters);
        // the source type in terms of the pattern's type parameters; a record is final, so the
        // pattern type is the source type or one of its subtypes, such as a sealed member
        ClassNode sourceAsSeenByPattern = GenericsUtils.findParameterizedType(sourceType.redirect(), genericPatternType);
        if (sourceAsSeenByPattern == null) return recordType;
        Map<GenericsTypeName, GenericsType> connections = new HashMap<>();
        extractGenericsConnections(connections, sourceType, sourceAsSeenByPattern);
        if (connections.isEmpty()) return recordType;
        return applyGenericsContext(connections, genericPatternType);
    }

    /**
     * The static type of component {@code index} of {@code recordType}: the
     * record component type with the record's type arguments applied, or
     * {@code null} when the type declares no such record component.
     */
    private static ClassNode getRecordPatternComponentType(final ClassNode recordType, final int index) {
        List<RecordComponentNode> components = recordType.redirect().getRecordComponents();
        if (index >= components.size()) return null;
        ClassNode componentType = components.get(index).getType();
        if (recordType.getGenericsTypes() != null) {
            componentType = applyGenericsContext(GenericsUtils.extractPlaceholders(recordType), componentType);
        }
        if (GenericsUtils.hasUnresolvedGenerics(componentType)) {
            componentType = componentType.getPlainNodeReference(); // an uninferred type parameter erases to its bound
        }
        return wrapTypeIfNecessary(componentType);
    }

    /**
     * The types of the {@code var}/{@code def} record component bindings of one
     * pattern (GEP-19), by name, computed from the pattern and the static type of
     * the matched value when first needed, which is after that value is visited.
     *
     * @param byDeclaration whether a binding is introduced by its declaration
     *                      (the matching steps of a switch arm) or by an
     *                      assignment within the match ({@code instanceof})
     */
    private record PatternBindingTypes(MatchPattern pattern, Supplier<ClassNode> sourceType, boolean byDeclaration, Map<String, ClassNode> types) {
        PatternBindingTypes(final MatchPattern pattern, final Supplier<ClassNode> sourceType, final boolean byDeclaration) {
            this(pattern, sourceType, byDeclaration, new HashMap<>());
        }

        ClassNode typeOf(final String name) {
            if (types.isEmpty()) collect(pattern, sourceType.get());
            return types.get(name);
        }

        private void collect(final MatchPattern pattern, final ClassNode source) {
            if (pattern instanceof RecordPattern record) {
                ClassNode recordType = inferRecordPatternType(source, record.type());
                for (int i = 0, n = record.components().size(); i < n; i += 1) {
                    MatchPattern component = record.components().get(i);
                    ClassNode componentType = getRecordPatternComponentType(recordType, i);
                    if (component instanceof BindingPattern binding) {
                        if (componentType != null) types.put(binding.name(), componentType);
                    } else {
                        collect(component, componentType != null ? componentType : OBJECT_TYPE);
                    }
                }
            } else if (pattern instanceof ListPattern list) {
                for (MatchPattern element : list.elements()) collect(element, OBJECT_TYPE);
            } else if (pattern instanceof MapPattern map) {
                for (MapPattern.Entry entry : map.entries()) collect(entry.value(), OBJECT_TYPE);
            }
        }
    }

    /**
     * Types the value assigned to a record component binding (GEP-19) as the
     * record component, when the assignment is the one the lowered pattern makes.
     */
    private void typePatternBinding(final BinaryExpression assignment, final Expression target, final Expression value) {
        if (patternBindingTypes != null && target instanceof VariableExpression variable
                && (assignment instanceof DeclarationExpression) == patternBindingTypes.byDeclaration()) {
            ClassNode type = patternBindingTypes.typeOf(variable.getName());
            if (type != null) storeType(value, type);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitPatternExpression(final PatternExpression expression) {
        if (!expression.isInstanceOf() || expression.getLowered() == null) {
            super.visitPatternExpression(expression);
            return;
        }
        PatternBindingTypes enclosingBindings = patternBindingTypes;
        patternBindingTypes = new PatternBindingTypes(expression.getPattern(), () -> getType(expression.getSource()), false);
        try {
            super.visitPatternExpression(expression);
        } finally {
            patternBindingTypes = enclosingBindings;
        }
    }

    private void addPatternSwitchWarning(final String text, final ASTNode node) {
        Token token = new Token(0, "", node.getLineNumber(), node.getColumnNumber()); // ASTNode to CSTNode
        SourceUnit source = getSourceUnit();
        ErrorCollector collector = typeCheckingContext.getErrorCollector();
        if (collector == null) {
            collector = source.getErrorCollector();
        }
        if (collector == null) {
            return;
        }
        collector.addWarning(new WarningMessage(WarningMessage.LIKELY_ERRORS, text, token, source));
    }

    private static boolean provablyDisjoint(final ClassNode subjectType, final ClassNode patternType) {
        if (isObjectType(subjectType)
                || subjectType.isArray() || patternType.isArray()
                || implementsInterfaceOrIsSubclassOf(patternType, subjectType)
                || implementsInterfaceOrIsSubclassOf(subjectType, patternType)) {
            return false;
        }
        if (subjectType.isInterface()) return Modifier.isFinal(patternType.getModifiers());
        if (patternType.isInterface()) return Modifier.isFinal(subjectType.getModifiers());
        return true; // unrelated classes
    }

    private boolean coversAllEnumConstants(final List<CaseStatement> caseStatements, final ClassNode enumType) {
        Set<String> remaining = new LinkedHashSet<>();
        for (FieldNode field : enumType.redirect().getFields()) {
            if (field.isEnum()) {
                remaining.add(field.getName());
            }
        }
        if (remaining.isEmpty() && enumType.isResolved()) {
            Object[] constants = enumType.getTypeClass().getEnumConstants();
            if (constants != null) {
                for (Object constant : constants) {
                    remaining.add(((Enum<?>) constant).name());
                }
            }
        }
        if (remaining.isEmpty()) {
            return false;
        }
        for (CaseStatement caseStatement : caseStatements) {
            Expression caseExpr = caseStatement.getExpression();
            if (caseExpr instanceof VariableExpression variable) {
                remaining.remove(variable.getName());
            } else if (caseExpr instanceof PropertyExpression property
                    && property.getObjectExpression() instanceof ClassExpression owner
                    && owner.getType().equals(enumType)
                    && property.getProperty() instanceof ConstantExpression name) {
                remaining.remove(name.getText());
            }
        }
        return remaining.isEmpty();
    }

    /** {@inheritDoc} */
    @Override
    protected void afterSwitchConditionExpressionVisited(final SwitchStatement statement) {
        typeCheckingContext.pushTemporaryTypeInfo();
        Expression conditionExpression = statement.getExpression();
        conditionExpression.putNodeMetaData(TYPE, getType(conditionExpression));
        rememberSubjectVariable(statement, conditionExpression);
    }

    /**
     * Types the subject variable of a pattern switch (GEP-19) as the selector
     * type, the way a for-loop variable is typed.
     */
    private void rememberSubjectVariable(final ASTNode switchNode, final Expression selector) {
        Parameter subject = getSubjectVariable(switchNode);
        if (subject != null) {
            typeCheckingContext.controlStructureVariables.put(subject, wrapTypeIfNecessary(selector.getNodeMetaData(TYPE)));
        }
        Parameter elements = getElementsVariable(switchNode);
        if (elements != null) { // the selector as a list, for the list pattern arms
            typeCheckingContext.controlStructureVariables.put(elements, LIST_TYPE.getPlainNodeReference());
        }
    }

    private void forgetSubjectVariable(final ASTNode switchNode) {
        Parameter subject = getSubjectVariable(switchNode);
        if (subject != null) {
            typeCheckingContext.controlStructureVariables.remove(subject);
        }
        Parameter elements = getElementsVariable(switchNode);
        if (elements != null) {
            typeCheckingContext.controlStructureVariables.remove(elements);
        }
    }

    /** {@inheritDoc} */
    @Override
    protected void afterSwitchCaseStatementsVisited(final SwitchStatement statement) {
        // GROOVY-8411: if any "case Type:" then "default:" contributes alternate type
        if (!statement.getDefaultStatement().isEmpty()) {
            Expression selectable = statement.getExpression();
            optInstanceOfTypeInfo(selectable, selectable.getNodeMetaData(TYPE));
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitCaseStatement(final CaseStatement statement) {
        PatternBindingTypes enclosingBindings = patternBindingTypes;
        Parameter enclosingSubject = patternSubject;
        if (statement.getExpression() instanceof PatternExpression label && label.getLowered() != null) {
            Parameter subject = label.getSubject(); // GEP-19: the arm's bindings are typed from the selector type
            patternBindingTypes = new PatternBindingTypes(label.getPattern(), () -> typeCheckingContext.controlStructureVariables.get(subject), true);
            patternSubject = subject;
        }
        try {
            visitCaseStatementWithinPatternScope(statement);
        } finally {
            patternBindingTypes = enclosingBindings;
            patternSubject = enclosingSubject;
        }
    }

    private void visitCaseStatementWithinPatternScope(final CaseStatement statement) {
        Expression selectable = selectableOfEnclosingSwitch();
        if (selectable == null) {
            super.visitCaseStatement(statement);
            return;
        }
        Expression expression = statement.getExpression();
        if (expression instanceof ClassExpression) { // GROOVY-8411: refine the switch type
            if (!optInstanceOfTypeInfo(selectable, expression.getType())) {
                pushInstanceOfTypeInfo(selectable, expression);
            }
        } else if (expression instanceof ClosureExpression) { // GROOVY-9854: propagate the switch type
            ClassNode inf = selectable.getNodeMetaData(TYPE);
            expression.putNodeMetaData(CLOSURE_ARGUMENTS, new ClassNode[]{inf});
            Parameter[] params = ((ClosureExpression) expression).getParameters();
            if (params != null && params.length == 1) {
                boolean lambda = (expression instanceof LambdaExpression);
                checkParamType(params[0], wrapTypeIfNecessary(inf), false, lambda);
            } else if (params == null || params.length > 1) {
                int paramCount = (params != null ? params.length : 0);
                addError("Incorrect number of parameters. Expected 1 but found " + paramCount, expression);
            }
        }
        Object selectableKey = extractTemporaryTypeInfoKey(selectable);
        typeCheckingContext.pushTemporaryTypeInfo(); // GROOVY-12428: narrowing within the case body
        super.visitCaseStatement(statement);
        List<ClassNode> bodyTypes = typeCheckingContext.temporaryIfBranchTypeInformation.pop().get(selectableKey);
        if (!GeneralUtils.mayCompleteNormally(statement.getCode())) { // same analysis as the bytecode generator
            typeCheckingContext.temporaryIfBranchTypeInformation
                .peek().remove(selectableKey);
            if (statement.getExpression() instanceof PatternExpression label && label.getSubject() != null) {
                // GEP-19: the pattern arm narrowed the subject variable
                typeCheckingContext.temporaryIfBranchTypeInformation.peek().remove(label.getSubject());
            }
            restoreTypeBeforeConditional(); // isolate assignment branch
        } else {
            Expression nextLabel = nextCaseLabel(statement, selectable);
            if (nextLabel != null && !(nextLabel instanceof ClassExpression)) {
                // the next case may be entered directly and its label does not
                // refine the selector, so no narrowing survives the fall through
                typeCheckingContext.temporaryIfBranchTypeInformation
                    .peek().remove(selectableKey);
            } else if (bodyTypes != null) {
                // the next case may be entered directly, so only the selector's narrowing
                // is kept, for the next label to join; that of other variables is dropped
                List<ClassNode> tti = typeCheckingContext.peekTemporaryTypeInfo(selectableKey);
                for (ClassNode type : bodyTypes) {
                    tti.removeIf(type::isDerivedFrom);
                    tti.add(type);
                }
            }
        }
    }

    /**
     * Returns the label of the case following the given one in the enclosing
     * switch, or {@code null} if it is the last case or the enclosing switch
     * cannot be found (the default statement, if any, has no label).
     */
    private Expression nextCaseLabel(final CaseStatement statement, final Expression selectable) {
        List<CaseStatement> caseStatements;
        SwitchStatement switchStatement = typeCheckingContext.getEnclosingSwitchStatement();
        if (switchStatement != null && switchStatement.getExpression() == selectable) {
            caseStatements = switchStatement.getCaseStatements();
        } else {
            SwitchExpression switchExpression = typeCheckingContext.getEnclosingSwitchExpression();
            if (switchExpression == null) return null;
            caseStatements = switchExpression.getCaseStatements();
        }
        int index = caseStatements.indexOf(statement);
        if (index < 0 || index + 1 == caseStatements.size()) return null;
        return caseStatements.get(index + 1).getExpression();
    }

    private void recordAssignment(final VariableExpression lhsExpr, final ClassNode rhsType) {
        typeCheckingContext.ifElseForWhileAssignmentTracker.computeIfAbsent(lhsExpr, lhs -> {
            ClassNode lhsType = lhs.getNodeMetaData(INFERRED_TYPE);
            List<ClassNode> types = new ArrayList<>(2);
            types.add(lhsType);
            return types;
        }).add(rhsType);
    }

    private void restoreTypeBeforeConditional() {
        typeCheckingContext.ifElseForWhileAssignmentTracker.forEach((var, types) -> {
            var.putNodeMetaData(INFERRED_TYPE, types.get(0));
        });
    }

    /**
     * Pushes a fresh assignment tracker and returns the previous tracker.
     */
    protected Map<VariableExpression, List<ClassNode>> pushAssignmentTracking() {
        Map<VariableExpression, List<ClassNode>> oldTracker = typeCheckingContext.ifElseForWhileAssignmentTracker;
        typeCheckingContext.ifElseForWhileAssignmentTracker = new HashMap<>();
        return oldTracker;
    }

    /**
     * Pops the current assignment tracker and applies any merged types.
     */
    protected Map<VariableExpression, ClassNode> popAssignmentTracking(final Map<VariableExpression, List<ClassNode>> oldTracker) {
        Map<VariableExpression, ClassNode> assignments = new HashMap<>();
        typeCheckingContext.ifElseForWhileAssignmentTracker.forEach((var, types) -> {
            types.stream().filter(t -> t != null && t != UNKNOWN_PARAMETER_TYPE) // GROOVY-6099, GROOVY-10294
                    .reduce(WideningCategories::lowestUpperBound).ifPresent(type -> {
                assignments.put(var, type);
                storeType(var, type);
            });
        });
        typeCheckingContext.ifElseForWhileAssignmentTracker = oldTracker;
        // GROOVY-9786, GROOVY-11450: nested conditional assignments
        if (oldTracker != null) {
            assignments.forEach(this::recordAssignment);
        }
        return assignments;
    }

    /** {@inheritDoc} */
    @Override
    public void visitArrayExpression(final ArrayExpression expression) {
        super.visitArrayExpression(expression);
        ClassNode elementType;
        List<Expression> expressions;
        if (expression.hasInitializer()) {
            elementType = expression.getElementType();
            expressions = expression.getExpressions();
        } else {
            elementType = int_TYPE;
            expressions = expression.getSizeExpression();
        }
        for (Expression elementExpr : expressions) {
            if (!checkCompatibleAssignmentTypes(elementType, getType(elementExpr), elementExpr, false)) {
                addStaticTypeError("Cannot convert from " + prettyPrintType(getType(elementExpr)) + " to " + prettyPrintType(elementType), elementExpr);
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public void visitCastExpression(final CastExpression expression) {
        ClassNode target = expression.getType();
        Expression source = expression.getExpression();
        if (target instanceof IntersectionTypeClassNode) { // GROOVY-11998
            validateAndApplyIntersectionCast((IntersectionTypeClassNode) target, expression, source);
        } else {
            // GROOVY-9997: a cast is also a target type for a generic call, which javac does not allow
            applyTargetType(target, source);
        }

        source.visit(this);

        if (expression.getNodeMetaData(TraitASTTransformation.FIELD_ASSIGNMENT) != null) {
            // GROOVY-12639: a value written to a trait field is checked as an assignment to the field
            ClassNode sourceType = isNullConstant(source) ? UNKNOWN_PARAMETER_TYPE : getInferredTypeFromTempInfo(source, getType(source));
            BinaryExpression assignment = assignX(varX("value", target), source, expression);
            typeCheckAssignment(assignment, assignment.getLeftExpression(), target, source, sourceType);
            return;
        }

        if (!expression.isCoerce() && !checkCast(target, source) && !checkMultiCatchCast(target, source)) {
            addStaticTypeError("Inconvertible types: cannot cast " + prettyPrintType(getType(source)) + " to " + prettyPrintType(target), expression);
        }
    }

    /**
     * A multi-catch parameter may be cast to any type it may be cast to as one of the types of
     * the multi-catch, as in javac.
     */
    private boolean checkMultiCatchCast(final ClassNode target, final Expression source) {
        ClassNode[] catchTypes = getMultiCatchTypes(source);
        if (catchTypes != null) { // GROOVY-12906
            for (ClassNode catchType : catchTypes) {
                if (checkCast(target, varX("_", catchType))) return true;
            }
        }
        return false;
    }

    /**
     * Returns the types of the multi-catch whose parameter {@code expression} names, or
     * {@code null} if it names no such parameter. The parser unpacks a multi-catch into one
     * catch clause per type, so the parameter of each clause has the type of that clause alone;
     * it records all the types for this.
     */
    private static ClassNode[] getMultiCatchTypes(final Expression expression) {
        if (expression instanceof VariableExpression ve && ve.getAccessedVariable() instanceof Parameter p) {
            return p.getNodeMetaData(CatchStatement.class);
        }
        return null;
    }

    /**
     * Validates JLS §4.9 well-formedness of an intersection cast target,
     * and for lambda / method-reference / closure operands picks the
     * SAM-bearing component as the primary functional target so that
     * parameter inference (and downstream lambda factory generation)
     * can proceed. Additional components are stored as
     * {@link StaticTypesMarker#LAMBDA_MARKERS} on both the cast and
     * source for use by the bytecode writers.
     */
    private void validateAndApplyIntersectionCast(final IntersectionTypeClassNode target,
                                                  final CastExpression expression,
                                                  final Expression source) {
        ClassNode[] components = target.getComponents();
        int classCount = 0;
        boolean classNotFirst = false;
        for (int i = 0, n = components.length; i < n; i += 1) {
            ClassNode c = components[i];
            if (isPrimitiveType(c)) {
                addStaticTypeError("Intersection type components must be reference types: " + prettyPrintType(c), expression);
            }
            if (!c.isInterface()) {
                classCount += 1;
                if (i != 0) classNotFirst = true;
                if (Modifier.isFinal(c.getModifiers())) {
                    addStaticTypeError("Intersection type may not include the final class " + prettyPrintType(c), expression);
                }
            }
        }
        if (classCount > 1) {
            addStaticTypeError("Intersection type may include at most one class component: " + prettyPrintType(target), expression);
        }
        if (classNotFirst) {
            addStaticTypeError("Class component of intersection type must come first: " + prettyPrintType(target), expression);
        }

        boolean isFunctionalSource = source instanceof ClosureExpression
                                  || source instanceof MethodReferenceExpression;
        if (!isFunctionalSource) return; // non-functional cast: just decompose check below

        ClassNode primary = null;
        List<ClassNode> markers = new ArrayList<>(components.length);
        for (ClassNode c : components) {
            if (!c.isInterface()) { markers.add(c); continue; }
            MethodNode sam = findSAM(c);
            if (sam == null) {
                markers.add(c); // marker interface
            } else if (primary == null) {
                primary = c;
            } else {
                addStaticTypeError("Intersection type for lambda/closure has multiple functional interface components: "
                        + prettyPrintType(primary) + " and " + prettyPrintType(c), expression);
                markers.add(c);
            }
        }
        if (primary == null) {
            addStaticTypeError("Intersection type for lambda/closure target has no functional interface component: " + prettyPrintType(target), expression);
            return;
        }
        applyTargetType(primary, source);
        expression.putNodeMetaData(PRIMARY_FUNCTIONAL_TYPE, primary);
        source.putNodeMetaData(PRIMARY_FUNCTIONAL_TYPE, primary);
        if (!markers.isEmpty()) {
            source.putNodeMetaData(LAMBDA_MARKERS, markers);
            expression.putNodeMetaData(LAMBDA_MARKERS, markers);
        }
        if (source instanceof LambdaExpression) {
            for (ClassNode m : markers) {
                if (m.equals(ClassHelper.SERIALIZABLE_TYPE)
                        || m.implementsInterface(ClassHelper.SERIALIZABLE_TYPE)) {
                    ((LambdaExpression) source).setSerializable(true);
                    break;
                }
            }
        }
    }

    /**
     * Checks whether the source expression can be cast to the supplied target type.
     */
    protected boolean checkCast(final ClassNode targetType, final Expression source) {
        if (targetType instanceof IntersectionTypeClassNode it) { // GROOVY-11998
            for (ClassNode component : it.getComponents()) {
                if (!checkCast(component, source)) return false;
            }
            return true;
        }
        if (isNullConstant(source)) {
            return !isPrimitiveType(targetType) || isPrimitiveBoolean(targetType); // GROOVY-6577
        }
        ClassNode sourceType = getType(source);
        if (targetType.isArray() && sourceType.isArray()) {
            ClassNode targetItemType = targetType.getComponentType();
            ClassNode sourceItemType = sourceType.getComponentType();
            return (isPrimitiveType(targetItemType) && !isPrimitiveBoolean(targetItemType))
                    ? isPrimitiveType(sourceItemType) // GROOVY-11371: primitive array only
                    : checkCast(targetItemType, varX("_", sourceItemType));
        } else if (isPrimitiveChar(targetType) && isStringType(sourceType)
                && source instanceof ConstantExpression && source.getText().length() == 1) {
            // ex: (char) 'c'
        } else if (isWrapperCharacter(targetType) && isStringType(sourceType)
                && source instanceof ConstantExpression && source.getText().length() == 1) {
            // ex: (Character) 'c'
        } else if (isNumberCategory(getWrapper(targetType)) && (isNumberCategory(getWrapper(sourceType)) || isPrimitiveChar(sourceType))) {
            // ex: (long) 0
        } else if (isPrimitiveChar(targetType) && isPrimitiveType(sourceType) && isNumberType(sourceType)) {
            // ex: (char) 0
        } else if (!Modifier.isFinal(sourceType.getModifiers()) && targetType.isInterface()) {
            // ex: TODO
        } else if (!Modifier.isFinal(targetType.getModifiers()) && sourceType.isInterface()) {
            // ex: TODO
        } else if (!isAssignableTo(targetType, sourceType) && !implementsInterfaceOrIsSubclassOf(sourceType, targetType)) {
            return false;
        }
        return true;
    }

    /** {@inheritDoc} */
    @Override
    public void visitTernaryExpression(final TernaryExpression expression) {
        Map<VariableExpression, List<ClassNode>> oldTracker = pushAssignmentTracking();
        typeCheckingContext.pushTemporaryTypeInfo(); // capture instanceof restriction
        if (!(expression instanceof ElvisOperatorExpression)) {
            expression.getBooleanExpression().visit(this);
        }
        Expression trueExpression = expression.getTrueExpression();
        ClassNode typeOfTrue = findCurrentInstanceOfClass(trueExpression, null);
        ClassNode visitedType = visitValueExpression(trueExpression);
        if (typeOfTrue == null) typeOfTrue = visitedType;
        Map<Object, List<ClassNode>> tti = typeCheckingContext.temporaryIfBranchTypeInformation.pop();

        typeCheckingContext.pushTemporaryTypeInfo();
        // GROOVY-8412 / GROOVY-11983: only invert when sound (no LOGICAL_AND in condition)
        if (!(expression instanceof ElvisOperatorExpression)
                && canInvertNarrowingForElseBranch(expression.getBooleanExpression())) {
            tti.forEach(this::putNotInstanceOfTypeInfo);
        }
        Expression falseExpression = expression.getFalseExpression();
        ClassNode typeOfFalse = visitValueExpression(falseExpression);
        typeCheckingContext.popTemporaryTypeInfo();

        ClassNode resultType;
        if (isNullConstant(trueExpression) && isNullConstant(falseExpression)) { // GROOVY-5523
            resultType = checkForTargetType(trueExpression, UNKNOWN_PARAMETER_TYPE);
        } else if (isNullConstant(trueExpression) || (isEmptyCollection(trueExpression)
                && isOrImplements(typeOfTrue, typeOfFalse))) { // [] : List/Collection/Iterable
            resultType = wrapTypeIfNecessary(checkForTargetType(falseExpression, typeOfFalse));
        } else if (isNullConstant(falseExpression) || (isEmptyCollection(falseExpression)
                && isOrImplements(typeOfFalse, typeOfTrue))) { // List/Collection/Iterable : []
            resultType = wrapTypeIfNecessary(checkForTargetType(trueExpression, typeOfTrue));
        } else {
            typeOfFalse = checkForTargetType(falseExpression, typeOfFalse);
            typeOfTrue = checkForTargetType(trueExpression, typeOfTrue);
            resultType = lowestUpperBound(typeOfTrue, typeOfFalse);
        }
        storeType(expression, resultType);
        popAssignmentTracking(oldTracker);
    }

    /**
     * @param expr true or false branch of ternary expression
     * @return the inferred type of {@code expr}
     */
    private ClassNode visitValueExpression(final Expression expr) {
        if (expr instanceof ClosureExpression) {
            applyTargetType(checkForTargetType(expr, null), expr);
        }
        expr.visit(this);
        return getType(expr);
    }

    /**
     * @param expr true or false branch of ternary expression
     * @param type the inferred type of {@code expr}
     */
    private ClassNode checkForTargetType(final Expression expr, final ClassNode type) {
        ClassNode targetType = null;
        MethodNode enclosingMethod = typeCheckingContext.getEnclosingMethod();
        MethodCall enclosingMethodCall = (MethodCall)typeCheckingContext.getEnclosingMethodCall();
        BinaryExpression enclosingExpression = typeCheckingContext.getEnclosingBinaryExpression();
        if (enclosingExpression != null
                && isAssignment(enclosingExpression.getOperation().getType())
                && isTypeSource(expr, enclosingExpression.getRightExpression())) {
            targetType = getDeclaredOrInferredType(enclosingExpression.getLeftExpression());
        } else if (enclosingMethodCall != null
                && InvocationWriter.makeArgumentList(enclosingMethodCall.getArguments())
                        .getExpressions().stream().anyMatch(arg -> isTypeSource(expr, arg))) {
            // TODO: locate method target parameter
        } else if (enclosingMethod != null
                && !enclosingMethod.isAbstract()
                && !enclosingMethod.isVoidMethod()
                && isTypeSource(expr, enclosingMethod)) {
             targetType = enclosingMethod.getReturnType();
        }

        if (expr instanceof ClosureExpression) { // GROOVY-10271, GROOVY-10272
            return isSAMType(targetType) ? targetType : type;
        }

        if (targetType == null)
            targetType = type.getPlainNodeReference();
        if (type == UNKNOWN_PARAMETER_TYPE) return targetType;

        if (expr instanceof ConstructorCallExpression) { // GROOVY-9972, GROOVY-9983, GROOVY-10114
            inferDiamondType((ConstructorCallExpression) expr, targetType);
        }

        return adjustForTargetType(type, targetType);
    }

    private static ClassNode adjustForTargetType(final ClassNode resultType, final ClassNode targetType) {
        if (targetType.isUsingGenerics()
                && missesGenericsTypes(resultType)
                // GROOVY-10324, GROOVY-10342, et al.
                && !resultType.isGenericsPlaceHolder()
            // A declared type variable has a bound. Do not paint the target
            // over "? extends T"; inference placeholders ("#E") still may.
            && !containsDeclaredTypeVariable(resultType)) {
            // unchecked assignment
            // List<Type> list = new LinkedList()
            // Iterable<Type> iter = new LinkedList()
            // Collection<Type> col1 = Collections.emptyList()
            // Collection<Type> col2 = Collections.emptyList() ?: []
            // Collection<Type> view = ConcurrentHashMap.newKeySet()

            // the inferred type of the binary expression is the type of the RHS
            // "completed" with generics type information available from the LHS
            if (targetType.equals(resultType)) {
                // GROOVY-6126, GROOVY-6558, GROOVY-6564, et al.
                if (!targetType.isGenericsPlaceHolder()) return targetType;
            } else {
                // GROOVY-5640, GROOVY-9033, GROOVY-10220, GROOVY-10235, GROOVY-10688, GROOVY-11192, et al.
                Map<GenericsTypeName, GenericsType> gt = new HashMap<>();
                ClassNode sc = resultType;
                for (;;) {
                    sc = getNextSuperClass(sc,targetType);
                    if (!gt.isEmpty()) {
                        // propagate resultType's generics
                        sc = applyGenericsContext(gt, sc);
                    }
                    if (sc == null || sc.equals(targetType)) {
                        gt.clear();
                        break;
                    }
                    // map of sc's type vars to resultType's type vars
                    extractGenericsConnections(gt, sc, sc.redirect());
                }
                extractGenericsConnections(gt, resultType, resultType.redirect());
                extractGenericsConnections(gt, targetType, sc); // maps rt's tv(s)

                return applyGenericsContext(gt, resultType.redirect());
            }
        }

        return resultType;
    }

    /** A type variable declared by the program, not an inference placeholder ({@code #T}). */
    private static boolean containsDeclaredTypeVariable(final ClassNode type) {
        if (type == null) return false;
        if (type.isArray()) return containsDeclaredTypeVariable(type.getComponentType());
        if (type.isGenericsPlaceHolder()) {
            String name = type.getUnresolvedName();
            return name != null && !name.startsWith("#");
        }
        GenericsType[] args = type.getGenericsTypes();
        if (args == null) return false;
        for (GenericsType arg : args) {
            if (arg.isPlaceholder()) {
                String name = arg.getName();
                if (name != null && !name.startsWith("#")) return true;
            }
            if (containsDeclaredTypeVariable(arg.getType())) return true;
            if (containsDeclaredTypeVariable(arg.getLowerBound())) return true;
            ClassNode[] upper = arg.getUpperBounds();
            if (upper != null) {
                for (ClassNode bound : upper) {
                    if (containsDeclaredTypeVariable(bound)) return true;
                }
            }
        }
        return false;
    }

    private static boolean isTypeSource(final Expression expr, final Expression right) {
        if (right instanceof TernaryExpression) {
            return isTypeSource(expr, ((TernaryExpression) right).getTrueExpression())
                || isTypeSource(expr, ((TernaryExpression) right).getFalseExpression());
        }
        return expr == right;
    }

    private static boolean isTypeSource(final Expression expr, final MethodNode mNode) {
        boolean[] returned = new boolean[1];

        mNode.getCode().visit(new CodeVisitorSupport() {
            @Override
            public void visitReturnStatement(final ReturnStatement returnStatement) {
                if (isTypeSource(expr, returnStatement.getExpression())) {
                    returned[0] = true;
                }
            }
            @Override
            public void visitClosureExpression(final ClosureExpression expression) {
            }
        });

        if (!returned[0]) {
            new ReturnAdder(returnStatement -> {
                if (isTypeSource(expr, returnStatement.getExpression())) {
                    returned[0] = true;
                }
            }).visitMethod(mNode);
        }

        return returned[0];
    }

    private static boolean isEmptyCollection(final Expression expr) {
        return isEmptyList(expr) || isEmptyMap(expr);
    }

    private static boolean isEmptyList(final Expression expr) {
        return expr instanceof ListExpression && ((ListExpression) expr).getExpressions().isEmpty();
    }

    private static boolean isEmptyMap(final Expression expr) {
        return expr instanceof MapExpression && ((MapExpression) expr).getMapEntryExpressions().isEmpty();
    }

    /** {@inheritDoc} */
    @Override
    public void visitTryCatchFinally(final TryCatchStatement statement) {
        Map<Parameter, ClassNode> vars = typeCheckingContext.controlStructureVariables;
        Map<VariableExpression, List<ClassNode>> oldTracker = pushAssignmentTracking();
        try {
            visitStatement(statement);
            statement.getResourceStatements().forEach(rsrc -> rsrc.visit(this));
            statement.getTryStatement().visit(this);
            for (CatchStatement catchStatement : statement.getCatchStatements()) {
                vars.put(catchStatement.getVariable(), catchStatement.getExceptionType());
                try {
                    restoreTypeBeforeConditional();
                    catchStatement.visit(this);
                } finally {
                    vars.remove(catchStatement.getVariable());
                }
            }
        } finally {
            popAssignmentTracking(oldTracker);
        }
        statement.getFinallyStatement().visit(this);
    }

    /**
     * Stores the inferred type for the supplied expression.
     */
    protected void storeType(final Expression exp, ClassNode cn) {
        if (cn == UNKNOWN_PARAMETER_TYPE) { // null for assignment or parameter
            // instead of storing an "unknown" type, reset the type information
            // by determining the declaration type of the expression
            cn = getOriginalDeclarationType(exp);
            // GROOVY-10356, GROOVY-10623: "def"
            if (isDynamicTyped(cn)) return;
        }
        if (cn != null && isPrimitiveType(cn)) {
            if (exp instanceof VariableExpression && ((VariableExpression) exp).isClosureSharedVariable()) {
                cn = getWrapper(cn);
            } else if (exp instanceof MethodCallExpression && ((MethodCallExpression) exp).isSafe()) {
                cn = getWrapper(cn);
            } else if (exp instanceof PropertyExpression && ((PropertyExpression) exp).isSafe()) {
                cn = getWrapper(cn);
            }
        }

        cn = withRareTypeFromOrigin(exp, cn);

        ClassNode oldValue = (ClassNode) exp.putNodeMetaData(INFERRED_TYPE, cn);
        if (oldValue != null) {
            // this may happen when a variable declaration type is wider than the subsequent assignment values
            // for example :
            // def o = 1 // first, an int
            // o = 'String' // then a string
            // o = new Object() // and eventually an object !
            // in that case, the INFERRED_TYPE corresponds to the current inferred type, while
            // DECLARATION_INFERRED_TYPE is the type which should be used for the initial type declaration
            ClassNode oldDIT = exp.getNodeMetaData(DECLARATION_INFERRED_TYPE);
            if (oldDIT != null) {
                exp.putNodeMetaData(DECLARATION_INFERRED_TYPE, cn == null ? oldDIT : lowestUpperBound(oldDIT, cn));
            } else {
                exp.putNodeMetaData(DECLARATION_INFERRED_TYPE, cn == null ? null : lowestUpperBound(oldValue, cn));
            }
        }

        if (exp instanceof VariableExpression var) {
            Variable accessedVariable = var.getAccessedVariable();
            if (accessedVariable instanceof VariableExpression) {
                if (accessedVariable != var)
                    storeType((VariableExpression) accessedVariable, cn);
            } else if (accessedVariable instanceof Parameter) {
                ((Parameter) accessedVariable).putNodeMetaData(INFERRED_TYPE, cn);
            }
            if (cn != null && var.isClosureSharedVariable()) {
                List<ClassNode> assignedTypes = typeCheckingContext.closureSharedVariablesAssignmentTypes.computeIfAbsent(var, k -> new LinkedList<>());
                assignedTypes.add(cn);
                sharedVariableTypesAdded.add(assignedTypes);
            }
            if (!var.isThisExpression() && !var.isSuperExpression() && !typeCheckingContext.temporaryIfBranchTypeInformation.isEmpty()) {
                // GROOVY-5226, GROOVY-11290: assignment voids instanceof
                pushInstanceOfTypeInfo(var, classX(VOID_TYPE));
            }
        }
    }

    /**
     * Rare types ({@code Outer<T>.Inner}) store the enclosing parameterization
     * on the origin type. Inference often produces a redirect of {@code Inner}
     * without that field; copy it at the {@link #storeType} write site so
     * {@link #getType} does not have to reconstruct it.
     */
    private static ClassNode withRareTypeFromOrigin(final Expression exp, final ClassNode cn) {
        if (cn == null || cn.getOuterClassType() != null) {
            return cn;
        }
        ClassNode origin = null;
        if (exp instanceof VariableExpression vexp) {
            origin = vexp.getOriginType();
        }
        if (origin == null || origin.getOuterClassType() == null) {
            return cn;
        }
        ClassNode copy = cn.getPlainNodeReference();
        copy.setGenericsTypes(origin.getGenericsTypes());
        copy.setOuterClassType(origin.getOuterClassType());
        return copy;
    }

    /**
     * Computes the result type of a binary operation.
     */
    protected ClassNode getResultType(ClassNode left, final int op, final ClassNode right, final BinaryExpression expr) {
        ClassNode leftRedirect = left.redirect();
        ClassNode rightRedirect = right.redirect();

        Expression leftExpression = expr.getLeftExpression();
        Expression rightExpression = expr.getRightExpression();

        if (op == EQUAL || op == ELVIS_EQUAL || op == NULL_COALESCE_EQUAL) {
            if (leftExpression instanceof VariableExpression) {
                ClassNode initialType = getOriginalDeclarationType(leftExpression);
                if (isDynamicTyped(initialType)) { // GROOVY-11353, GROOVY-11375
                    ClassNode inferredType = leftExpression.getNodeMetaData(INFERRED_TYPE);
                    if (inferredType != null ? !isPrimitiveType(inferredType) : Boolean.TRUE.equals(initialType.getNodeMetaData("non-primitive type"))) {
                        initialType = OBJECT_TYPE;
                    }
                }

                if (isPrimitiveType(rightRedirect) && (initialType.isDerivedFrom(Number_TYPE) || (isObjectType(initialType) && !isDynamicTyped(initialType)))) {
                    return getWrapper(right);
                }

                if (isPrimitiveType(initialType) && (isNumberType(initialType) ? rightRedirect.isDerivedFrom(Number_TYPE) : rightRedirect == getWrapper(initialType))) { // GROOVY-10359, GROOVY-6574
                    return getUnwrapper(right);
                }

                // as anything can be assigned to a String, Class or [Bb]oolean, return the left type instead.
                // A parameterized Class must keep the right-hand type when that is a Class: substituting
                // the target would make Class<?> assignable to Class<? extends CharSequence>.
                if (isWildcardLeftHandSide(initialType) && !isObjectType(initialType)
                        && !(isClassType(initialType) && initialType.isUsingGenerics() && isClassType(right))) {
                    return initialType;
                }
            } else if (isClassType(left) && left.isUsingGenerics() && !isClassType(right)) {
                // a target that is not a variable, such as a field initializer, a property, attribute or map
                // entry write, or an array element: a value that is not a Class is converted as for a raw Class
                return left;
            }

            if (!isObjectType(leftRedirect)) {
                if (rightExpression instanceof ListExpression) {
                    if (LIST_TYPE.equals(leftRedirect)
                            || ITERABLE_TYPE.equals(leftRedirect)
                            || Collection_TYPE.equals(leftRedirect)
                            || ArrayList_TYPE.isDerivedFrom(leftRedirect)) { // GROOVY-6912
                        return getLiteralResultType(left, right, ArrayList_TYPE); // GROOVY-7128
                    }
                    if (SET_TYPE.equals(leftRedirect)
                            || LinkedHashSet_TYPE.isDerivedFrom(leftRedirect)) { // GROOVY-6912
                        return getLiteralResultType(left, right, LinkedHashSet_TYPE); // GROOVY-7128
                    }
                    ClassNode defaultType = literalDefaultImplementation(leftRedirect, rightExpression);
                    if (defaultType != null) { // GROOVY-12643
                        return getLiteralResultType(left, right, defaultType);
                    }
                    if (isCopyableCollectionType(leftRedirect)) { // GROOVY-12643
                        return getLiteralResultType(left, right, leftRedirect);
                    }
                } else if (rightExpression instanceof MapExpression) {
                    if (MAP_TYPE.equals(leftRedirect)
                            || LinkedHashMap_TYPE.isDerivedFrom(leftRedirect)) {
                        return getLiteralResultType(left, right, LinkedHashMap_TYPE); // GROOVY-7128, GROOVY-9844
                    }
                    ClassNode defaultType = literalDefaultImplementation(leftRedirect, rightExpression);
                    if (defaultType != null) { // GROOVY-12643
                        return getLiteralResultType(left, right, defaultType);
                    }
                } else if (rightExpression instanceof ClosureExpression
                        || rightExpression instanceof MethodPointerExpression) {
                    if (isSAMType(leftRedirect)) {
                        return left; // coercion
                    }
                }
            }

            return right;
        }

        if (isBoolIntrinsicOp(op)) {
            return boolean_TYPE;
        }

        if (op == FIND_REGEX) {
            return Matcher_TYPE;
        }

        if (isArrayOp(op)) {
            if (isOrImplements(left, MAP_TYPE) && (isStringType(right) || isGStringOrGStringStringLUB(right))) { // GROOVY-5700, GROOVY-6668, GROOVY-8212, GROOVY-8788
                PropertyExpression prop = propX(leftExpression, rightExpression); // m['xx'] -> m.xx
                return existsProperty(prop, !typeCheckingContext.isTargetOfEnclosingAssignment(expr))
                            ? getType(prop) : getTypeForMapPropertyExpression(left, prop);
            }
            Expression copy = binX(leftExpression, expr.getOperation(), rightExpression);
            copy.setSourcePosition(expr); // do not propagate BINARY_EXP_TARGET, etc.
            MethodNode method = findMethodOrFail(copy, left, "getAt", rightRedirect);
            boolean target = isTargetOfAssignment(expr);
            if (method != null && copy.getNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER) != null && !target) {
                // GROOVY-12511: the getAt of an enclosing instance of the left operand is written as that call
                method = findMethodOrFail(expr, left, "getAt", rightRedirect);
            } else if (target) {
                // GROOVY-12511: x[i]++ and x[i] += v read x[i] with the getAt of an enclosing instance of x, as dynamic
                // Groovy does; the subscript stays one, for the write, so the read is recorded for the static writer
                boolean enclosing = method != null && copy.getNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER) != null;
                expr.putNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER, enclosing ? copy.getNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER) : null);
                expr.putNodeMetaData(DIRECT_METHOD_CALL_TARGET, enclosing ? method : null);
            }
            if (method != null && !isNumberCategory(getWrapper(rightRedirect))) {
                return inferReturnTypeGenerics(left, method, rightExpression);
            }
            return inferComponentType(left, right);
        }

        String operationName = getOperationName(op);
        if (operationName == null) throw new GroovyBugError(
                "Unknown result type for binary operator " + op);
        // the left operand is determining the result of the operation
        // for primitives and their wrapper we use a fixed table here:
        ClassNode mathResultType = getMathResultType(op, leftRedirect, rightRedirect, operationName);
        if (mathResultType != null) {
            return mathResultType;
        }
        // GROOVY-9006: compare to null for types that overload equals
        if ("equals".equals(operationName) && (left == UNKNOWN_PARAMETER_TYPE
                                            || right == UNKNOWN_PARAMETER_TYPE)) {
            return boolean_TYPE;
        }
        // GROOVY-5890: do not mix Class<Type> with Type
        if (leftExpression instanceof ClassExpression) {
            left = CLASS_Type.getPlainNodeReference();
        }
        MethodNode method = findMethodOrFail(expr, left, operationName, right);
        if (method != null) {
            if (op == COMPARE_NOT_IN && isDefaultExtension(method)) {
                // GROOVY-10915: a user-defined isCase still drives `in` (GROOVY-9848 only
                // changes Map/CharSequence), so fall back to dynamic dispatch when present.
                MethodNode isCase = findMethodOrFail(expr, left, "isCase", right);
                if (isCase != null && !isDefaultExtension(isCase)) return null; // require dynamic dispatch
            }

            storeTargetMethod(expr, method);
            typeCheckMethodsWithGenericsOrFail(left, new ClassNode[]{right}, method, expr);

            Parameter[] parameters = (method instanceof ExtensionMethodNode emn ? emn.getExtensionMethodNode() : method).getParameters();
            if (parameters.length > 0 && isFunctionalLiteral(rightExpression)) { // an operand is compiled like an argument
                ClassNode functionalType = getFunctionalTypeArgument(left, method, args(rightExpression), 0, parameters[parameters.length - 1].getType());
                if (functionalType != null) {
                    rightExpression.putNodeMetaData(PARAMETER_TYPE, functionalType);
                    // a method reference was visited before the operator method gave its functional interface
                    // type; the method it calls is selected by the parameter types of that type, as for an argument
                    if (rightExpression instanceof MethodReferenceExpression)
                        rightExpression.putNodeMetaData(CLOSURE_ARGUMENTS, GenericsUtils.parameterizeSAM(functionalType).getV1());
                }
            }

            if (isAssignment(op)) return left;
            if (!"compareTo".equals(operationName))
                return inferReturnTypeGenerics(left, method, args(rightExpression));
        }

        if (isCompareToBoolean(op)) return boolean_TYPE;
        if (op == COMPARE_TO) return int_TYPE;
        return null;
    }

    /**
     * For "{@code List<Type> x = [...]}" or "{@code Set<Type> y = [...]}", etc.
     * the literal may be composed of subtypes of {@code Type}. In these cases,
     * {@code ArrayList<Type>} is an appropriate result type for the expression.
     */
    private static ClassNode getLiteralResultType(final ClassNode targetType, final ClassNode sourceType, final ClassNode baseType) {
        ClassNode resultType = sourceType.equals(baseType) ? sourceType
                : GenericsUtils.parameterizeType(sourceType, baseType.getPlainNodeReference());

        if (targetType.getGenericsTypes() != null
                && !GenericsUtils.buildWildcardType(targetType).isCompatibleWith(resultType)) {
            BiPredicate<GenericsType, GenericsType> isEqualOrSuper = (target, source) -> {
                if (target.isCompatibleWith(source.getType())) {
                    return true;
                }
                if (!target.isPlaceholder() && !target.isWildcard()) {
                    return GenericsUtils.buildWildcardType(getCombinedBoundType(target)).isCompatibleWith(source.getType());
                }
                return false;
            };

            GenericsType[] lgt = targetType.getGenericsTypes(), rgt = resultType.getGenericsTypes();
            if (IntStream.range(0, lgt.length).allMatch(i -> isEqualOrSuper.test(lgt[i], rgt[i]))) {
                resultType = GenericsUtils.parameterizeType(targetType, baseType.getPlainNodeReference());
            }
        }

        return resultType;
    }

    private static ClassNode getMathResultType(final int op, final ClassNode leftRedirect, final ClassNode rightRedirect, final String operationName) {
        if (isNumberType(leftRedirect) && isNumberType(rightRedirect)) {
            if (isOperationInGroup(op)) {
                if (isIntCategory(leftRedirect) && isIntCategory(rightRedirect)) return int_TYPE;
                if (isLongCategory(leftRedirect) && isLongCategory(rightRedirect)) return long_TYPE;
                if (isFloat(leftRedirect) && isFloat(rightRedirect)) return float_TYPE;
                if (isDouble(leftRedirect) && isDouble(rightRedirect)) return double_TYPE;
            } else if (isPowerOperator(op)) {
                return Number_TYPE;
            } else if (isBitOperator(op) || op == INTDIV || op == INTDIV_EQUAL) {
                if (isIntCategory(getUnwrapper(leftRedirect)) && isIntCategory(getUnwrapper(rightRedirect)))
                    return int_TYPE;
                if (isLongCategory(getUnwrapper(leftRedirect)) && isLongCategory(getUnwrapper(rightRedirect)))
                    return long_TYPE;
                if (isBigIntCategory(getUnwrapper(leftRedirect)) && isBigIntCategory(getUnwrapper(rightRedirect)))
                    return BigInteger_TYPE;
            } else if (isCompareToBoolean(op) || op == COMPARE_EQUAL || op == COMPARE_NOT_EQUAL) {
                return boolean_TYPE;
            }
        } else if (isPrimitiveChar(leftRedirect) && isPrimitiveChar(rightRedirect)) {
            if (isCompareToBoolean(op) || op == COMPARE_EQUAL || op == COMPARE_NOT_EQUAL) {
                return boolean_TYPE;
            }
        }

        if (isShiftOperation(operationName) && isNumberCategory(leftRedirect) && isLongCategory(getUnwrapper(rightRedirect))) {
            return leftRedirect;
        }

        if (isNumberCategory(getWrapper(leftRedirect)) && isNumberCategory(getWrapper(rightRedirect))) {
            switch (op) {
              case DIVIDE:
              case DIVIDE_EQUAL:
                // divisions may produce different results depending on operand types;
                // the runtime uses floating-point math when either operand is a Float
                // or Double, wrapper or primitive, and BigDecimal math for integral,
                // BigInteger and BigDecimal operands (GROOVY-12355)
                if (isFloatingCategory(getUnwrapper(leftRedirect)) || isFloatingCategory(getUnwrapper(rightRedirect))) {
                    if (!isPrimitiveType(leftRedirect) || !isPrimitiveType(rightRedirect)) {
                        return Double_TYPE;
                    }
                    return double_TYPE;
                }
                if (DIVIDE == op) {
                    if (isBigDecCategory(getUnwrapper(leftRedirect)) && isBigDecCategory(getUnwrapper(rightRedirect))) {
                        return BigDecimal_TYPE;
                    }
                    return Number_TYPE; // an operand of unknown category may be a Double or Float at runtime
                }
                // falls through
              case MOD:
              case MOD_EQUAL:
              case REMAINDER:
              case REMAINDER_EQUAL:
                return leftRedirect;
            }

            if (isOperationInGroup(op)) {
                return getGroupOperationResultType(leftRedirect, rightRedirect);
            }
        }

        return null;
    }

    /**
     * Returns the result type for grouped numeric operations such as addition.
     */
    protected static ClassNode getGroupOperationResultType(final ClassNode a, final ClassNode b) {
        if (!isDoubleCategory(getUnwrapper(a)) || !isDoubleCategory(getUnwrapper(b))) {
            // an operand typed as Number (or a Number subtype outside every category) may
            // hold any category at runtime: a floating-point partner still decides the
            // result, otherwise only Number is certain (GROOVY-12355)
            if (isFloatingCategory(getUnwrapper(a)) || isFloatingCategory(getUnwrapper(b))) return Double_TYPE;
            return Number_TYPE;
        }
        if (isBigIntCategory(a) && isBigIntCategory(b)) return BigInteger_TYPE;
        if (isBigDecCategory(a) && isBigDecCategory(b)) return BigDecimal_TYPE;
        if (isBigDecimalType(a) || isBigDecimalType(b)) return BigDecimal_TYPE;
        if (isBigIntegerType(a) || isBigIntegerType(b)) {
            if (isBigIntCategory(a) && isBigIntCategory(b)) return BigInteger_TYPE;
            return BigDecimal_TYPE;
        }
        if (isPrimitiveDouble(a) || isPrimitiveDouble(b)) return double_TYPE;
        if (isWrapperDouble(a) || isWrapperDouble(b)) return Double_TYPE;
        if (isPrimitiveFloat(a) || isPrimitiveFloat(b)) return float_TYPE;
        if (isWrapperFloat(a) || isWrapperFloat(b)) return Float_TYPE;
        if (isPrimitiveLong(a) || isPrimitiveLong(b)) return long_TYPE;
        if (isWrapperLong(a) || isWrapperLong(b)) return Long_TYPE;
        if (isPrimitiveInt(a) || isPrimitiveInt(b)) return int_TYPE;
        if (isWrapperInteger(a) || isWrapperInteger(b)) return Integer_TYPE;
        if (isPrimitiveShort(a) || isPrimitiveShort(b)) return short_TYPE;
        if (isWrapperShort(a) || isWrapperShort(b)) return Short_TYPE;
        if (isPrimitiveByte(a) || isPrimitiveByte(b)) return byte_TYPE;
        if (isWrapperByte(a) || isWrapperByte(b)) return Byte_TYPE;
        if (isPrimitiveChar(a) || isPrimitiveChar(b)) return char_TYPE;
        if (isWrapperCharacter(a) || isWrapperCharacter(b)) return Character_TYPE;
        return Number_TYPE;
    }

    /**
     * GEP-20: probe the static return type of {@code rhs.getAt(IntRange)} on
     * {@code receiverType}, so the rest binder can be typed against the actual
     * slice type rather than a hard-coded {@code List<T>}. Returns the resolved
     * slice type (e.g. {@code String} for a String receiver, {@code BitSet} for
     * a BitSet receiver, the user-declared return type for custom classes), or
     * {@code null} if the receiver has no resolvable {@code getAt(IntRange)}.
     *
     * <p>Mirrors {@link #inferComponentType} but for the IntRange overload.
     * Method resolution runs under a swallowed error collector so a missing
     * overload doesn't surface as a static-type error.</p>
     */
    protected ClassNode inferRangeSliceType(final ClassNode receiverType) {
        if (receiverType == null || receiverType.equals(OBJECT_TYPE)) return null;
        // Stream has a getAt(IntRange) extension that materialises eagerly into a List —
        // antithetical to GEP-20's "no silent materialisation of unbounded sources" rule.
        // Stream RHS routes through Path A (lazy iterator wrap) instead, so exclude it
        // from Path B here regardless of getAt(IntRange) availability.
        if (GeneralUtils.isOrImplements(receiverType, STREAM_TYPE)) return null;
        if (receiverType.isArray()) {
            // Arrays don't carry a getAt(IntRange) method per se — it's a DGM extension
            // (ArrayGroovyMethods.getAt(T[], IntRange)) returning List<T>. Mirror that
            // here so we don't depend on STC catching the extension on array types.
            return GenericsUtils.makeClassSafeWithGenerics(LIST_TYPE,
                    new GenericsType(ClassHelper.getWrapper(receiverType.getComponentType())));
        }
        MethodCallExpression mce = callX(varX("#", receiverType), "getAt",
                varX("range", ClassHelper.make(IntRange.class)));
        mce.setImplicitThis(false);
        typeCheckingContext.pushErrorCollector();
        try {
            visitMethodCallExpression(mce);
        } finally {
            typeCheckingContext.popErrorCollector();
        }
        MethodNode target = mce.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        // No matching overload, or resolved to a too-generic catch-all on Object — punt.
        if (target == null || target.getDeclaringClass().equals(OBJECT_TYPE)) return null;
        ClassNode sliceType = getType(mce);
        if (sliceType == null || sliceType.equals(OBJECT_TYPE)) return null;
        return sliceType;
    }

    /**
     * Infers the component type addressed by subscript or iterator access.
     */
    protected ClassNode inferComponentType(final ClassNode receiverType, final ClassNode subscriptType) {
        ClassNode componentType = null;
        if (receiverType.isArray()) { // GROOVY-11335
            componentType = receiverType.getComponentType();
        } else {
            MethodCallExpression mce;
            if (subscriptType != null) { // GROOVY-5521: check for a suitable "getAt(T)" method
                mce = callX(varX("#", receiverType), "getAt", varX("selector", subscriptType));
            } else { // GROOVY-8133: check for an "iterator()" method
                mce = callX(varX("#", receiverType), "iterator");
            }
            mce.setImplicitThis(false); // GROOVY-8943

            typeCheckingContext.pushErrorCollector();
            try {
                visitMethodCallExpression(mce);
            } finally {
                typeCheckingContext.popErrorCollector();
            }

            if (subscriptType != null) {
                componentType = getType(mce);
            } else {
                ClassNode iteratorType = getType(mce);
                GenericsType[] iteratorGenerics = iteratorType.getGenericsTypes();
                if (isOrImplements(iteratorType, Iterator_TYPE) && (iteratorGenerics != null
                        // ignore the iterator(Object) extension method, since it makes *everything* appear iterable
                        || !mce.<MethodNode>getNodeMetaData(DIRECT_METHOD_CALL_TARGET).getDeclaringClass().equals(OBJECT_TYPE))) {
                    componentType = iteratorGenerics != null ? getCombinedBoundType(iteratorGenerics[0]) : OBJECT_TYPE;
                }
            }
        }
        return componentType;
    }

    /**
     * Records on {@code x++}, {@code ++x}, {@code x--} or {@code --x} whether the selected
     * {@code next()} or {@code previous()} is a method of an enclosing instance of the
     * operand, not of the operand itself: static compilation then calls it
     * on that enclosing instance, as dynamic Groovy does, see
     * {@link StaticTypesMarker#ENCLOSING_INSTANCE_OF_RECEIVER}.
     */
    private void storeEnclosingInstanceOfOperand(final Expression origin, final MethodNode method, final Expression operand, final ClassNode operandType) {
        origin.putNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER, // not kept from an earlier visit
                isMethodOfEnclosingInstanceOfReceiver(method, operand, operandType) ? operandType : null);
    }

    /**
     * Finds a matching method or reports a static type error when none is available.
     */
    protected MethodNode findMethodOrFail(final Expression expr, final ClassNode receiver, final String name, final ClassNode... args) {
        List<MethodNode> methods = findMethodThrough(getOperatorReceiver(expr), receiver, name, args);
        if (methods.isEmpty() && (expr instanceof BinaryExpression be)) {
            MethodCallExpression call = callX(be.getLeftExpression(), name, be.getRightExpression());
            methods = extension.handleMissingMethod(receiver, name, args(be.getLeftExpression()), args, call);
        }
        if (methods.isEmpty()) {
            addNoMatchingMethodError(receiver, name, args, expr);
        } else {
            if (areCategoryMethodCalls(methods, name, args)) {
                addCategoryMethodCallError(expr);
            }
            methods = disambiguateMethods(methods, receiver, args, expr);
            if (methods.size() == 1) {
                MethodNode method = methods.get(0);
                if (expr instanceof BinaryExpression be) { // GROOVY-12511: an operator of an enclosing instance of the left operand
                    expr.putNodeMetaData(ENCLOSING_INSTANCE_OF_RECEIVER, isMethodOfEnclosingInstanceOfReceiver(method, be.getLeftExpression(), receiver) ? receiver : null);
                }
                return method;
            } else {
                addAmbiguousErrorMessage(methods, name, args, expr);
            }
        }
        return null;
    }

    private List<MethodNode> disambiguateMethods(List<MethodNode> methods, final ClassNode receiver, final ClassNode[] arguments, final Expression call) {
        if (methods.size() > 1 && receiver != null && arguments != null) {
            List<MethodNode> filteredWithGenerics = new LinkedList<>();
            for (MethodNode method : methods) {
                if (typeCheckMethodsWithGenerics(receiver, arguments, method)
                        && (method.getModifiers() & Opcodes.ACC_BRIDGE) == 0) {
                    filteredWithGenerics.add(method);
                }
            }
            if (filteredWithGenerics.size() == 1) {
                return filteredWithGenerics;
            }

            methods = extension.handleAmbiguousMethods(methods, call);
        }

        if (methods.size() > 1 && call instanceof MethodCall) {
            String methodName = ((MethodCall) call).getMethodAsString();
            methods = methods.stream().filter(m -> m.getName().equals(methodName)).collect(Collectors.toList());
        }

        return methods;
    }

    /**
     * Formats a method list for diagnostics.
     */
    protected static String prettyPrintMethodList(final List<MethodNode> nodes) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0, n = nodes.size(); i < n; i += 1) {
            MethodNode node = nodes.get(i);
            sb.append(prettyPrintType(node.getReturnType()));
            sb.append(" ");
            sb.append(prettyPrintTypeName(node.getDeclaringClass()));
            sb.append("#");
            sb.append(toMethodParametersString(node.getName(), extractTypesFromParameters(node.getParameters())));
            if (i < n - 1) sb.append(", ");
        }
        sb.append("]");
        return sb.toString();
    }

    /**
     * Indicates whether all candidates are category-style extension methods.
     */
    protected boolean areCategoryMethodCalls(final List<MethodNode> foundMethods, final String name, final ClassNode[] args) {
        boolean category = false;
        if ("use".equals(name) && args != null && args.length >= 2 && args[args.length - 1].equals(CLOSURE_TYPE)) {
            category = true;
            for (MethodNode method : foundMethods) {
                if (!isDefaultExtension(method)) {
                    category = false;
                    break;
                }
            }
        }
        return category;
    }

    /**
     * Returns methods defined for the specified receiver and adds "non-existing"
     * methods that will be generated afterwards by the compiler; for example if
     * a method is using default values and the class node is not compiled yet.
     *
     * @param receiver the type to search for methods
     * @param name     the name of the methods to return
     * @return the methods that are defined on the receiver completed with stubs for future methods
     */
    protected List<MethodNode> findMethodsWithGenerated(final ClassNode receiver, final String name) {
        if (receiver.isArray()) {
            if (name.equals("clone")) { // GROOVY-10319: array clone -- <https://docs.oracle.com/javase/specs/jls/se8/html/jls-10.html#jls-10.7>
                MethodNode clone = new MethodNode("clone", Opcodes.ACC_PUBLIC, OBJECT_TYPE, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, null);
                clone.setDeclaringClass(OBJECT_TYPE); // retain Object for declaringClass and returnType
                clone.setNodeMetaData(INFERRED_RETURN_TYPE, receiver);
                return Collections.singletonList(clone);
            } else {
                return OBJECT_TYPE.getMethods(name);
            }
        }

        List<MethodNode> methods = receiver.getMethods(name);

        // GROOVY-5166, GROOVY-9890, GROOVY-10700: non-static interface/trait methods
        Set<ClassNode> done = new HashSet<>();
        for (ClassNode next = receiver; next != null; next = next.getSuperClass()) {
            done.add(next);
            for (ClassNode face : next.getAllInterfaces()) {
                if (done.add(face)) {
                    for (MethodNode mn : face.getDeclaredMethods(name)) {
                        if (mn.isPublic() && !mn.isStatic()) methods.add(mn);
                    }
                }
            }
        }

        if (receiver.isInterface()) {
            methods.addAll(OBJECT_TYPE.getMethods(name));
        }

        if (!receiver.isResolved() && !methods.isEmpty()) {
            methods = withDefaultArgumentMethods(methods);
        }

        return methods;
    }

    /**
     * Finds candidate methods matching the supplied receiver, name, and argument types.
     * <p>
     * A private method that the receiver only inherits from a superclass is not a
     * candidate, as it is not a member of the receiver (JLS 8.2) and dynamic Groovy
     * does not find it there either. It stays one when it is declared by the declared
     * type of the receiver variable, which flow typing may have narrowed to a subclass
     * (this type is known only under static compilation, where the call is made
     * through it), when it is static and the call is not written on an instance of
     * a class outside its declaring class, when the call is made in its declaring class,
     * and when the receiver is an enum constant body or an anonymous class created in
     * a static context nested in its declaring class, which calls it on itself, see
     * {@link #removeInheritedPrivateMethods}.
     * <p>
     * When the receiver is a class whose code this is, or an inner class that is a
     * subclass of one, and none of its own methods accepts the argument types (or
     * none are given), the methods of its outer classes are candidates too, from the
     * nearest one out to the first that has a method accepting them, and only the
     * static ones beyond a class that has no enclosing instance: dynamic Groovy calls
     * such a method on the enclosing instance, and static compilation does too, see
     * {@link StaticTypesMarker#ENCLOSING_INSTANCE_OF_RECEIVER}. For a receiver that is
     * the class itself, as in a static method, only its static methods count.
     * <p>
     * These rules are for calls. A method pointer or reference ({@code x.&m},
     * {@code x::m}) is resolved elsewhere, with the exceptions for an enum constant
     * body and a static method of an enclosing class only, because dynamic Groovy
     * fails on the others. Like a call, it may name a method that the receiver lacks
     * and one of its enclosing instances has, nearest first.
     */
    protected List<MethodNode> findMethod(ClassNode receiver, final String name, final ClassNode... args) {
        if (isPrimitiveType(receiver)) receiver = getWrapper(receiver);
        boolean staticOnlyReceiver = this.staticOnlyReceiver; // set for the class that a Class receiver wraps, below
        this.staticOnlyReceiver = false;

        List<MethodNode> methods;
        if ("<init>".equals(name)) {
            if (receiver.isInterface()) {
                methods = EMPTY_METHODNODE_LIST;
            } else {
                methods = withDefaultArgumentMethods(receiver.getDeclaredConstructors());
                if (methods.isEmpty()) {
                    Parameter[] parameters = receiver.isArray() ? new Parameter[]{new Parameter(int_TYPE, "array_length")} : Parameter.EMPTY_ARRAY;
                    var defaultConstructor = new ConstructorNode(Opcodes.ACC_PUBLIC, parameters, ClassNode.EMPTY_ARRAY, GENERATED_EMPTY_STATEMENT);
                    defaultConstructor.setDeclaringClass(receiver);
                    methods.add(defaultConstructor);
                }
            }
        } else {
            List<MethodNode> declaredAndInherited = findMethodsWithGenerated(receiver, name);
            methods = removeInheritedPrivateMethods(declaredAndInherited, receiver, declaredReceiverType, true);
            if (args != null && methods.size() < declaredAndInherited.size()) {
                // GROOVY-12610: where the receiver has no method of its own for the arguments, dynamic Groovy calls a
                // private method of a superclass from a subclass nested in that superclass, as static compilation does
                List<MethodNode> reachable = new ArrayList<>();
                for (MethodNode method : declaredAndInherited) {
                    if (!method.isStatic() && !methods.contains(method)
                            && isReachableThroughNestedSubclass(method.getDeclaringClass(), receiver, !instanceReceiver)) {
                        reachable.add(method);
                    }
                }
                if (!reachable.isEmpty() && chooseBestMethod(receiver, filterMethodsByVisibility(methods, typeCheckingContext.getEnclosingClassNode()), args).isEmpty()) {
                    methods = new ArrayList<>(methods);
                    methods.addAll(reachable);
                }
            }
            if ("call".equals(name) && receiver.isInterface()) {
                MethodNode sam = findSAM(receiver);
                if (sam != null && !"call".equals(sam.getName())) {
                    MethodNode callMethod = new MethodNode("call", sam.getModifiers(), sam.getReturnType(), sam.getParameters(), sam.getExceptions(), sam.getCode());
                    callMethod.setDeclaringClass(sam.getDeclaringClass());
                    callMethod.setSourcePosition(sam);
                    callMethod.setSynthetic(true);
                    methods.add(callMethod);
                }
            }
            if (receiver.getOuterClass() != null && isTypeOfEnclosingClass(receiver)
                    // dynamic Groovy turns to the enclosing instance only for a method the receiver lacks, and javac to the innermost
                    // class; a receiver that is the class itself, as in a static method, has only its static methods
                    && (args == null || (chooseBestMethod(receiver, filterMethodsByVisibility(allowStaticAccessToMember(methods, staticOnlyReceiver), typeCheckingContext.getEnclosingClassNode()), args).isEmpty()
                        // nor for an extension method of an inner subclass of this class, such as println; one of this class itself competes with the outer methods, as before
                        && (typeCheckingContext.getEnclosingClassNodes().contains(receiver)
                            || chooseBestMethod(receiver, findDGMMethodsForClassNode(getSourceUnit().getClassLoader(), receiver, name), args).isEmpty())))) {
                boolean staticOnly = staticOnlyReceiver || hasNoEnclosingInstance(receiver);
                for (ClassNode outer = receiver; (outer = outer.getOuterClass()) != null;
                        staticOnly = staticOnly || hasNoEnclosingInstance(outer)) {
                    List<MethodNode> outerMethods = allowStaticAccessToMember(removeInheritedPrivateMethods(findMethodsWithGenerated(outer, name), outer, null, true), staticOnly);
                    methods.addAll(outerMethods);
                    // dynamic Groovy tries the nearest enclosing instance first, and stops at one that has an applicable method
                    if (args != null && !chooseBestMethod(outer, filterMethodsByVisibility(outerMethods, typeCheckingContext.getEnclosingClassNode()), args).isEmpty()) break;
                }
            }
            if (args == null || args.length == 0) {
                // check for property accessor
                String pname = extractPropertyNameFromMethodName("get", name);
                if (pname == null) {
                    pname = extractPropertyNameFromMethodName("is", name);
                }
                PropertyNode property = null;
                if (pname != null) {
                    property = findProperty(receiver, pname);
                    if (property != null && property.getGetterName() != null && !name.equals(property.getGetterName())) {
                        property = null; // explicit getter name, e.g. record component accessor
                    }
                }
                if (property == null) {
                    out: // look for property via getGetterName() for non-canonical case
                    for (ClassNode cn = receiver; cn != null; cn = cn.getSuperClass()) {
                        for (PropertyNode pn : cn.getProperties()) {
                            if (name.equals(pn.getGetterName())) {
                                property = pn;
                                break out;
                            }
                        }
                    }
                }
                // GROOVY-12525: invent only an accessor Verifier will emit, and point the
                // call at the property that emits it. A subclass property that declares
                // getX must not be given a synthetic boolean isX when a superclass
                // property is what actually emits isX (possibly with another return type).
                if (property != null && property.getDeclaringClass() != null
                        && property.getDeclaringClass().getGetterMethod(name) == null) {
                    PropertyNode generated = hierarchyGeneratesAccessor(property, name);
                    if (generated != null && generated.getDeclaringClass() != null) {
                        MethodNode node = new MethodNode(name, Opcodes.ACC_PUBLIC | (generated.isStatic() ? Opcodes.ACC_STATIC : 0),
                                generated.getOriginType(), Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, GENERATED_EMPTY_STATEMENT);
                        node.setDeclaringClass(generated.getDeclaringClass());
                        node.setSynthetic(true);
                        // first, where a compiled class has its getter, so that it is preferred over an
                        // interface method the same way; unlike the setter below no abstract-only gate is
                        // needed: getGetterMethod already covers the class, its superclasses and default
                        // methods, and a subclass override is dropped whichever comes first
                        methods.add(0, node);
                    }
                }
            } else if (args.length == 1 && (methods.isEmpty()
                    || methods.stream().allMatch(MethodNode::isAbstract))) { // GROOVY-10922
                // check for property mutator
                String pname = extractPropertyNameFromMethodName("set", name);
                if (pname != null) {
                    PropertyNode property = findProperty(receiver, pname);
                    if (property != null && !property.isFinal() && property.getDeclaringClass() != null
                            // only a setter that Verifier will emit; an explicit one may have been dropped, e.g. one that is private and only inherited
                            && (property.getSetterBlock() != null || (!property.isPrivate() && needsGeneratedAccessor(property.getDeclaringClass(), property.getDeclaringClass().getSetterMethod(name, false))))) {
                        ClassNode type = property.getOriginType();
                        // GROOVY-12229: the synthetic mutator accepts whatever the property
                        // assignment form accepts, including implicit conversions like GString-String
                        if (isAssignableTo(wrapTypeIfNecessary(args[0]), wrapTypeIfNecessary(type))) {
                            MethodNode node = new MethodNode(name, Opcodes.ACC_PUBLIC | (property.isStatic() ? Opcodes.ACC_STATIC : 0),
                                    VOID_TYPE, new Parameter[]{new Parameter(type, name)}, ClassNode.EMPTY_ARRAY, GENERATED_EMPTY_STATEMENT);
                            node.setDeclaringClass(property.getDeclaringClass());
                            node.setSynthetic(true);
                            // first, where a compiled class has its setter, so that it is preferred
                            // over an interface method the same way
                            methods.add(0, node);
                        }
                    }
                }
            }
        }

        if (!name.endsWith("init>")) { // also search for extension methods
            methods.addAll(findDGMMethodsForClassNode(getSourceUnit().getClassLoader(), receiver, name));
        }
        methods = filterMethodsByVisibility(methods, typeCheckingContext.getEnclosingClassNode());
        List<MethodNode> chosen = chooseBestMethod(receiver, methods, args);
        if (!chosen.isEmpty()) return chosen;

        // GROOVY-5566
        if (receiver instanceof InnerClassNode && ((InnerClassNode) receiver).isAnonymous() && methods.size() == 1 && args != null && "<init>".equals(name)) {
            MethodNode constructor = methods.get(0);
            if (constructor.getParameters().length == args.length) {
                return methods;
            }
        }

        if (isClassClassNodeWrappingConcreteType(receiver)) { // GROOVY-6802, GROOVY-6803, GROOVY-9415
            this.staticOnlyReceiver = true;
            List<MethodNode> result = findMethod(receiver.getGenericsTypes()[0].getType(), name, args);
            result = allowStaticAccessToMember(result, true); // GROOVY-11427
            if (!result.isEmpty()) return result;
        }

        if (isGStringType(receiver)) {
            return findMethod(STRING_TYPE, name, args);
        }

        return EMPTY_METHODNODE_LIST;
    }

    /**
     * Removes the private methods that {@code type} only inherits from a superclass
     * (JLS 8.2). A method declared by {@code declaredType} is kept: that is the
     * declared type of a variable whose inferred type is the narrower type. The
     * cases that dynamic Groovy runs are kept as well. For a call and for a method
     * reference or pointer: a private method of the enum of an enum constant body,
     * which the meta-class of the body finds, and a private static method of a class
     * that encloses {@code type}, which dynamic Groovy finds in the outer class. For
     * a call, also any other private static method, unless the call is written on an
     * instance, whose meta-class does not offer it, a private method called from its
     * declaring class, and one called on an anonymous class created in a static
     * context that is nested in the declaring class, which has no enclosing instance
     * and calls the method on itself. For a method reference or pointer these are
     * not kept, because dynamic Groovy fails on those.
     */
    private List<MethodNode> removeInheritedPrivateMethods(final List<MethodNode> methods, final ClassNode type, final ClassNode declaredType, final boolean call) {
        ClassNode enclosingClass = typeCheckingContext.getEnclosingClassNode();
        boolean selfWithoutEnclosingInstance = type.equals(enclosingClass)
                && hasNoEnclosingInstance(enclosingClass) && !Modifier.isStatic(enclosingClass.getModifiers());
        Predicate<MethodNode> inherited = method -> isInheritedPrivateMethod(method, type)
                && !method.getDeclaringClass().equals(declaredType)
                && !(method.isStatic() && ((call && !instanceReceiver) || type.getOuterClasses().contains(method.getDeclaringClass())))
                && !isPrivateMethodOfEnumOfConstantBody(method, type)
                && !(call && (method.getDeclaringClass().equals(enclosingClass)
                        || (selfWithoutEnclosingInstance && enclosingClass.getOuterClasses().contains(method.getDeclaringClass()))))
                // GROOVY-12610: a method pointer or reference reaches what a call from the class that makes it reaches
                && !(!call && !method.isStatic() && isReachableThroughNestedSubclass(method.getDeclaringClass(), type, !instanceReceiver));
        if (methods.stream().noneMatch(inherited)) return methods;

        List<MethodNode> result = new ArrayList<>(methods);
        result.removeIf(inherited);
        return result;
    }

    /**
     * Determines if the selected method is not a member of the receiver type
     * but one of an enclosing instance of the receiver, as {@link #findMethod}
     * offers the methods of the outer classes for a receiver of the class whose
     * code this is: dynamic Groovy calls such a method on that enclosing
     * instance. A private method of a superclass is not a member of the
     * receiver (JLS 8.2), unless it is called in its declaring class or through
     * a variable declared with it under static compilation, see
     * {@link #removeInheritedPrivateMethods}.
     */
    private boolean isMethodOfEnclosingInstanceOfReceiver(final MethodNode method, final Expression objectExpression, final ClassNode receiverType) {
        if (method.isStatic() || method instanceof ExtensionMethodNode
                || isSuperExpression(objectExpression) || objectExpression instanceof ClassExpression) {
            return false;
        }
        if (implementsInterfaceOrIsSubclassOf(receiverType, method.getDeclaringClass())
                && !(method.isPrivate() && removeInheritedPrivateMethods(List.of(method), receiverType, getDeclaredReceiverType(objectExpression), true).isEmpty())) {
            return false; // a member of the receiver
        }
        return findEnclosingInstanceTypeWithMethod(receiverType, method) != null;
    }

    /**
     * Determines if {@code method} is a private method of the enum that {@code type},
     * an enum constant body, extends: the meta-class of the body finds it there.
     */
    private static boolean isPrivateMethodOfEnumOfConstantBody(final MethodNode method, final ClassNode type) {
        return type.redirect() instanceof EnumConstantClassNode && method.getDeclaringClass().equals(type.getUnresolvedSuperClass());
    }

    /**
     * Determines if the selected method is one of the receiver itself, as a
     * meta-class lookup on the receiver finds it: not a method of an outer class,
     * static or one of an enclosing instance, that {@link #findMethod} offers for
     * a receiver of the class whose code this is.
     */
    private boolean isMethodOfReceiver(final MethodNode method, final Expression objectExpression, final ClassNode receiverType) {
        return (method instanceof ExtensionMethodNode || implementsInterfaceOrIsSubclassOf(receiverType, method.getDeclaringClass()))
                && !isMethodOfEnclosingInstanceOfReceiver(method, objectExpression, receiverType);
    }

    /**
     * Determines if {@code type} is a class whose code this is, or a subclass
     * of one that is an inner class itself, so that a method of an outer class
     * may be one of its enclosing instance.
     */
    private boolean isTypeOfEnclosingClass(final ClassNode type) {
        List<ClassNode> enclosingClasses = typeCheckingContext.getEnclosingClassNodes();
        return enclosingClasses.contains(type) || (type.getOuterClass() != null && enclosingClasses.stream().anyMatch(type::isDerivedFrom));
    }

    /**
     * Returns the declared type of a variable through which a private member of
     * that type may be used although flow typing narrows the variable to a
     * subclass. Only statically compiled code uses the member of the declared
     * type; dynamic dispatch looks for it on the meta-class of the object's
     * class, which offers no private member of a superclass, so elsewhere this
     * is {@code null}.
     */
    private ClassNode getDeclaredReceiverType(final Expression expression) {
        return isStaticDispatchScope() ? getDeclaredType(expression) : null;
    }

    /**
     * Finds the methods for a call through {@code objectExpression}, which may
     * reach a private method of its declared type, see {@link #getDeclaredReceiverType}.
     */
    private List<MethodNode> findMethodThrough(final Expression objectExpression, final ClassNode receiver, final String name, final ClassNode... args) {
        return findMethodWithDeclaredType(getDeclaredReceiverType(objectExpression), isInstanceReceiver(objectExpression), receiver, name, args);
    }

    /**
     * Determines if a call through {@code objectExpression} is written on an instance,
     * not on a class, "this" or "super": dynamic Groovy then looks the method up on the
     * meta-class of that instance, see {@link #removeInheritedPrivateMethods}.
     */
    private static boolean isInstanceReceiver(final Expression objectExpression) {
        return objectExpression != null && !(objectExpression instanceof ClassExpression)
                && !isThisExpression(objectExpression) && !isSuperExpression(objectExpression);
    }

    /**
     * Finds the methods as {@link #findMethod} does, with {@code declaredType} as the
     * declared type of the receiver variable: a private method that it declares is
     * kept although the receiver only inherits it. With {@code null}, none is kept for
     * that reason, see {@link #removeInheritedPrivateMethods}. {@code instance} tells
     * if the call is written on an instance, see {@link #isInstanceReceiver}.
     */
    private List<MethodNode> findMethodWithDeclaredType(final ClassNode declaredType, final boolean instance, final ClassNode receiver, final String name, final ClassNode... args) {
        ClassNode previous = declaredReceiverType;
        boolean previousInstance = instanceReceiver;
        declaredReceiverType = declaredType;
        instanceReceiver = instance;
        try {
            return findMethod(receiver, name, args);
        } finally {
            declaredReceiverType = previous;
            instanceReceiver = previousInstance;
        }
    }

    /**
     * Finds the methods again for an expression that the first pass checked,
     * with the declared receiver type and in the class of the first pass, so
     * that the same private members are found.
     */
    private List<MethodNode> findMethodInSecondPass(final SecondPassExpression<?> wrapper, final ClassNode receiver, final String name, final ClassNode... args) {
        ClassNode enclosingClass = wrapper.getEnclosingClass();
        if (enclosingClass != null) typeCheckingContext.pushEnclosingClassNode(enclosingClass);
        try {
            return findMethodWithDeclaredType(wrapper.getDeclaredReceiverType(), true, receiver, name, args); // the receiver is a variable
        } finally {
            if (enclosingClass != null) typeCheckingContext.popEnclosingClassNode();
        }
    }

    /**
     * Determines if {@code expr}, a binary expression being checked, is the
     * left-hand side of the assignment that encloses it, as {@code x[i]} is in
     * {@code x[i] = v}, {@code x[i] += v} and {@code x[i]++}.
     */
    private boolean isTargetOfAssignment(final BinaryExpression expr) {
        for (BinaryExpression be : typeCheckingContext.getEnclosingBinaryExpressionStack()) {
            if (be == null) break; // a left-hand side re-purposed, as for a setter call
            if (be != expr) return be.getLeftExpression() == expr && isAssignment(be.getOperation().getType());
        }
        return false;
    }

    /**
     * Returns the operand on which an operator calls its method: the left operand
     * of a binary operator, or the operand itself, as {@link #findMethodOrFail} is
     * given for {@code ++} and {@code --}. For {@code -x}, {@code +x} and {@code ~x}
     * it is the unary expression, which has no declared type: static compilation
     * calls their methods dynamically, as it does {@code putAt} for {@code x[i] = v}.
     */
    private static Expression getOperatorReceiver(final Expression expr) {
        return expr instanceof BinaryExpression be ? be.getLeftExpression() : expr;
    }

    /**
     * Returns the methods of {@code type} that a call through the current receiver
     * may use: those of {@link #findMethodsWithGenerated} without a private method
     * that {@code type} only inherits, as {@link #findMethod} selects them.
     */
    List<MethodNode> findCallableMethodsWithGenerated(final ClassNode type, final String name) {
        return removeInheritedPrivateMethods(findMethodsWithGenerated(type, name), type, declaredReceiverType, true);
    }

    /**
     * Returns the declared type of a variable, which flow typing may have narrowed:
     * the origin type of a variable that is not {@code this} or {@code super} and
     * not a dynamic variable, or else {@code null}.
     */
    private static ClassNode getDeclaredType(final Expression expression) {
        if (expression instanceof VariableExpression variable && !variable.isThisExpression() && !variable.isSuperExpression()) {
            Variable target = findTargetVariable(variable);
            if (!(target instanceof DynamicVariable)) return target.getOriginType();
        }
        return null;
    }

    /**
     * The property from {@code property}'s declaring class upward for which
     * Verifier will emit {@code name}, or null. A more specific property that
     * does not emit the accessor does not hide one emitted by a superclass.
     */
    private static PropertyNode hierarchyGeneratesAccessor(final PropertyNode property, final String name) {
        ClassNode start = property.getDeclaringClass();
        if (start == null) return null;
        for (ClassNode cn = start; cn != null; cn = cn.getSuperClass()) {
            PropertyNode candidate = (cn == start) ? property : cn.getProperty(property.getName());
            if (candidate == null) {
                for (PropertyNode pn : cn.getProperties()) {
                    if (name.equals(pn.getGetterName())) {
                        candidate = pn;
                        break;
                    }
                }
            }
            if (candidate != null && generatesPropertyGetter(candidate, name)) return candidate;
        }
        return null;
    }

    /**
     * Mirrors accessor generation in {@code Verifier#visitProperty}: a no-arg
     * getter is emitted for {@code getX} (or an explicit getter name), and a
     * primitive {@code boolean} property also emits {@code isX}, unless an
     * accessor of either name is already declared on the property's class or
     * a visible final superclass accessor cannot be replaced.
     */
    private static boolean generatesPropertyGetter(final PropertyNode property, final String name) {
        ClassNode owner = property.getDeclaringClass();
        if (owner == null) return false;

        String explicitName = property.getGetterName();
        String getterName = explicitName != null ? explicitName : "get" + capitalize(property.getName());
        boolean primitiveBoolean = explicitName == null && isPrimitiveBoolean(property.getType());
        String isserName = primitiveBoolean ? "is" + capitalize(property.getName()) : null;
        if (!name.equals(getterName) && !name.equals(isserName)) return false;

        if (property.getGetterBlock() == null) {
            if (property.isPrivate()) return false;
            boolean searchSupers = !property.isStatic();
            MethodNode getter = owner.getGetterMethod(getterName, searchSupers);
            if (getter == null && primitiveBoolean) {
                getter = owner.getGetterMethod(isserName, searchSupers);
            }
            if (!needsGeneratedAccessor(owner, getter)) return false;
        }
        return true;
    }

    /** Same replacement rule as {@code Verifier} for an existing property accessor. */
    private static boolean needsGeneratedAccessor(final ClassNode owner, final MethodNode existing) {
        if (existing == null) return true;
        ClassNode declaringClass = existing.getDeclaringClass();
        if (declaringClass == owner) return false;
        return declaringClass == null || !(existing.isFinal() && !existing.isPrivate()
                && (!existing.isPackageScope() || inSamePackage(declaringClass, owner)));
    }

    private PropertyNode findProperty(final ClassNode receiver, final String name) {
        for (ClassNode cn = receiver; cn != null; cn = cn.getSuperClass()) {
            PropertyNode property = cn.getProperty(name);
            if (property != null) return property;

            if (!cn.isStaticClass() && cn.getOuterClass() != null
                    && typeCheckingContext.getEnclosingClassNodes().contains(cn)) {
                ClassNode outer = cn.getOuterClass();
                do {
                    property = outer.getProperty(name);
                    if (property != null) return property;
                } while (!outer.isStaticClass() && (outer = outer.getOuterClass()) != null);
            }
        }
        return null;
    }

    /**
     * Given a method name and a prefix, returns the name of the property that should be looked up,
     * following the java beans rules. For example, "getName" would return "name", while
     * "getFullName" would return "fullName".
     * If the prefix is not found, returns null.
     *
     * @param prefix     the method name prefix ("get", "is", "set", ...)
     * @param methodName the method name
     * @return a property name if the prefix is found and the method matches the java beans rules, null otherwise
     */
    public static String extractPropertyNameFromMethodName(final String prefix, final String methodName) {
        if (prefix == null || methodName == null) return null;
        if (methodName.startsWith(prefix) && prefix.length() < methodName.length()) {
            String result = methodName.substring(prefix.length());
            String propertyName = decapitalize(result);
            if (result.equals(capitalize(propertyName))) return propertyName;
        }
        return null;
    }

    /**
     * Inferred type for the expression, or its declared type when inference produced nothing.
     */
    private ClassNode inferredOrDeclaredType(final Expression expression) {
        ClassNode inferred = getType(expression);
        return inferred != null ? inferred : expression.getType();
    }

    /**
     * Returns the inferred type for the supplied AST node.
     */
    protected ClassNode getType(final ASTNode node) {
        ClassNode type = node.getNodeMetaData(INFERRED_TYPE);
        if (type != null) {
            return type;
        }

        if (node instanceof ClassExpression) {
            type = ((ClassExpression) node).getType();
            return GenericsUtils.makeClassSafe0(CLASS_Type, new GenericsType(type));
        }

        if (node instanceof VariableExpression vexp) {
            type = isTraitSelf(vexp);
            if (type != null) return makeSelf(type);
            if (vexp.isThisExpression()) return makeThis();
            if (vexp.isSuperExpression()) return makeSuper();

            Variable variable = vexp.getAccessedVariable();
            if (variable instanceof FieldNode fieldNode) {
                ClassNode fieldType = fieldNode.getOriginType();
                if (!fieldNode.isStatic() && GenericsUtils.hasUnresolvedGenerics(fieldType)) {
                    ClassNode declType = fieldNode.getDeclaringClass(), thisType = typeCheckingContext.getEnclosingClassNode();
                    fieldType = resolveGenericsWithContext(extractPlaceHolders(thisType, declType), fieldType);
                }
                return fieldType;
            }
            if (variable != vexp && variable instanceof VariableExpression) {
                return getType((VariableExpression) variable);
            }
            if (variable instanceof Parameter parameter) {
                if (getTemporaryTypesForExpression(vexp).isEmpty()) { // not instanceof
                    // check if the parameter is part of a control structure (for loop)
                    type = typeCheckingContext.controlStructureVariables.get(parameter);
                    if (type == null) { // else check closure metadata
                        type = getTypeFromClosureArguments(parameter);
                    }
                }
                if (type != null) {
                    storeType(vexp, type);
                    return type;
                }
                return getType(parameter);
            }
            return vexp.getOriginType();
        }

        if (node instanceof Parameter || node instanceof FieldNode || node instanceof PropertyNode) {
            return ((Variable) node).getOriginType();
        }

        if (node instanceof MethodNode) {
            type = ((MethodNode) node).getReturnType();
            ClassNode inferred = getInferredReturnType(node);
            return inferred != null ? inferred : type;
        }

        if (node instanceof MethodCall) {
            if (node instanceof ConstructorCallExpression) {
                return ((ConstructorCallExpression) node).getType();
            }
            MethodNode target = node.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
            if (target != null) {
                return getType(target);
            }
        }

        if (node instanceof ClosureExpression) {
            type = CLOSURE_TYPE.getPlainNodeReference();
            ClassNode returnType = getInferredReturnType(node);
            if (returnType != null) {
                type.setGenericsTypes(new GenericsType[]{
                    new GenericsType(wrapTypeIfNecessary(returnType))
                });
            }
            type.putNodeMetaData(CLOSURE_ARGUMENTS, closureParameterCount((ClosureExpression) node));
            return type;
        }

        if (node instanceof ListExpression) {
            type = inferListExpressionType((ListExpression) node);
            node.putNodeMetaData(INFERRED_TYPE, type);
            return type;
        }

        if (node instanceof MapExpression) {
            type = inferMapExpressionType((MapExpression) node);
            node.putNodeMetaData(INFERRED_TYPE, type);
            return type;
        }

        if (node instanceof RangeExpression re) {
            ClassNode fromType = getType(re.getFrom());
            ClassNode toType = getType(re.getTo());
            if (fromType.equals(toType)) {
                type = wrapTypeIfNecessary(fromType);
            } else {
                type = wrapTypeIfNecessary(lowestUpperBound(fromType, toType));
            }
            return GenericsUtils.makeClassSafe0(RANGE_TYPE, new GenericsType(type));
        }

        if (node instanceof SpreadExpression) {
            type = getType(((SpreadExpression) node).getExpression());
            type = inferComponentType(type, null); // for list literal
            if (type == null) // GROOVY-11572: not an iterable
                type = UNKNOWN_PARAMETER_TYPE;
            return type;
        }

        if (node instanceof UnaryPlusExpression) {
            return getType(((UnaryPlusExpression) node).getExpression());
        }

        if (node instanceof UnaryMinusExpression) {
            return getType(((UnaryMinusExpression) node).getExpression());
        }

        if (node instanceof BitwiseNegationExpression) {
            return getType(((BitwiseNegationExpression) node).getExpression());
        }

        return ((Expression) node).getType();
    }

    private ClassNode getTypeFromClosureArguments(final Parameter parameter) {
        for (TypeCheckingContext.EnclosingClosure enclosingClosure : typeCheckingContext.getEnclosingClosureStack()) {
            ClosureExpression closureExpression = enclosingClosure.getClosureExpression();
            ClassNode[] closureParamTypes = closureExpression.getNodeMetaData(CLOSURE_ARGUMENTS);
            if (closureParamTypes != null) {
                Parameter[] parameters = closureExpression.getParameters();
                if (parameters != null) {
                    final int n = parameters.length;
                    String parameterName = parameter.getName();
                    if (n == 0 && parameterName.equals("it")) {
                        return closureParamTypes.length > 0 ? closureParamTypes[0] : null;
                    }
                    for (int i = 0; i < n; i += 1) {
                        if (parameterName.equals(parameters[i].getName())) {
                            return closureParamTypes.length > i ? closureParamTypes[i] : null;
                        }
                    }
                }
            }
        }
        return null;
    }

    /**
     * Whether the property is a static property of a trait read in a method of its helper, through the
     * {@code $self} or {@code $static$self} parameter, or through the implicit this of a closure or lambda,
     * which is that parameter too. The trait reads such a property with a static accessor.
     */
    private boolean isStaticPropertyOfTraitSelf(final PropertyExpression property) {
        if (!(property.getObjectExpression() instanceof VariableExpression receiver)) return false;
        Variable self = receiver.getAccessedVariable();
        if (receiver.isThisExpression() && property.isImplicitThis() && typeCheckingContext.getEnclosingClosure() != null) {
            MethodNode method = typeCheckingContext.getEnclosingMethod(); // a closure or lambda in a trait method
            if (method == null || method.getParameters().length == 0) return false;
            self = method.getParameters()[0];
        }
        if (!(self instanceof Parameter)) return false;
        ClassNode trait = null;
        if (Traits.THIS_OBJECT.equals(self.getName())) {
            trait = self.getType();
        } else if (Traits.STATIC_THIS_OBJECT.equals(self.getName()) && isClassClassNodeWrappingConcreteType(self.getType())) {
            trait = self.getType().getGenericsTypes()[0].getType();
        }
        if (trait == null || !Traits.isTrait(trait)) return false;
        // the getter the trait transformation generates, or an explicit one; the property is a closure, and only a
        // boolean property is read through an isser
        String getter = "get" + capitalize(property.getPropertyAsString());
        for (ClassNode t : Traits.findTraits(trait)) {
            MethodNode method = t.getDeclaredMethod(getter, Parameter.EMPTY_ARRAY);
            if (method != null && method.isStatic()) return true;
        }
        return false;
    }

    private static ClassNode makeSelf(final ClassNode trait) {
        Set<ClassNode> selfTypes = Traits.collectSelfTypes(trait, new LinkedHashSet<>());
        if (!selfTypes.isEmpty()) {
            selfTypes.add(trait);
            return newIntersectionTypeClassNode(selfTypes);
        }
        return trait;
    }

    private ClassNode makeSuper() {
        return makeType(typeCheckingContext.getEnclosingClassNode().getUnresolvedSuperClass(), typeCheckingContext.isInStaticContext);
    }

    /**
     * Tells whether the owner of the innermost enclosing closure or lambda is an
     * enclosing closure. A lambda that is statically compiled to a native lambda
     * is owned by the enclosing instance (or class) at any depth of nesting.
     */
    private boolean hasClosureOwner() {
        List<TypeCheckingContext.EnclosingClosure> enclosingClosures = typeCheckingContext.getEnclosingClosureStack();
        if (enclosingClosures.size() < 2) return false;
        ClosureExpression closure = enclosingClosures.get(0).getClosureExpression();
        return !(closure instanceof LambdaExpression && isStaticDispatchScope()
                && isFunctionalInterface(closure.getNodeMetaData(PARAMETER_TYPE)));
    }

    private ClassNode makeThis() {
        return makeType(typeCheckingContext.getEnclosingClassNode(), typeCheckingContext.isInStaticContext);
    }

    /**
     * Returns the type of the this object of the enclosing closure, which is also its owner when it is not
     * nested in another closure. In an instance method or instance initializer of a trait, the trait
     * transformation rehydrates each closure written there to the {@code $self} parameter, and a closure in a
     * lambda gets the this object of the lambda, which is {@code $self} too, so it is the type of the instance
     * the trait is applied to.
     */
    private ClassNode makeThisObject() {
        MethodNode method = typeCheckingContext.getEnclosingMethod();
        if (method != null && method.getParameters().length > 0 && Traits.isTrait(method.getDeclaringClass().getOuterClass())) {
            Parameter self = method.getParameters()[0];
            if (Traits.THIS_OBJECT.equals(self.getName()) && Traits.isTrait(self.getType())) {
                return makeSelf(self.getType());
            }
        }
        return makeThis();
    }

    /**
     * Wrap type in Class&lt;&gt; if usingClass==true.
     */
    private static ClassNode makeType(final ClassNode cn, final boolean usingClass) {
        if (usingClass) {
            ClassNode clazzType = CLASS_Type.getPlainNodeReference();
            clazzType.setGenericsTypes(new GenericsType[]{new GenericsType(cn)});
            return clazzType;
        } else {
            return cn;
        }
    }

    /**
     * Stores the inferred return type of a closure or method.  We are using a
     * separate key to store inferred return type because the inferred type of
     * a closure is {@link Closure}, which is different from the inferred type
     * of the code of the closure.
     *
     * @param node a {@link ClosureExpression} or {@link MethodNode}
     * @param type the inferred return type of the code
     * @return The old value of the inferred type.
     */
    protected ClassNode storeInferredReturnType(final ASTNode node, final ClassNode type) {
        if (node instanceof ClosureExpression) {
            if (node.getNodeMetaData(INFERRED_TYPE) != null) {
                return getInferredReturnType(node); // GROOVY-11079
            } else {
                return (ClassNode) node.putNodeMetaData(INFERRED_RETURN_TYPE, type);
            }
        }
        throw new IllegalArgumentException("Storing inferred return type is only allowed on closures but found " + node.getClass());
    }

    /**
     * Returns the inferred return type of a closure or method, if stored on the
     * AST node. This method doesn't perform any type inference by itself.
     *
     * @param node a {@link ClosureExpression} or {@link MethodNode}
     * @return The expected return type.
     */
    protected ClassNode getInferredReturnType(final ASTNode node) {
        return node.getNodeMetaData(INFERRED_RETURN_TYPE);
    }

    /**
     * Indicates whether the expression is the {@code null} constant.
     */
    protected static boolean isNullConstant(final Expression expression) {
        return expression instanceof ConstantExpression && ((ConstantExpression) expression).isNullExpression();
    }

    /**
     * Indicates whether the expression represents {@code this}.
     */
    protected static boolean isThisExpression(final Expression expression) {
        return expression instanceof VariableExpression && ((VariableExpression) expression).isThisExpression();
    }

    /**
     * Indicates whether the expression represents {@code super}.
     */
    protected static boolean isSuperExpression(final Expression expression) {
        if (expression instanceof PropertyExpression) { // GROOVY-11256
            return "super".equals(((PropertyExpression) expression).getPropertyAsString())
                && ((PropertyExpression) expression).getObjectExpression() instanceof ClassExpression;
        }
        return expression instanceof VariableExpression && ((VariableExpression) expression).isSuperExpression();
    }

    /**
     * Infers the static type of a list literal.
     */
    protected ClassNode inferListExpressionType(final ListExpression list) {
        ClassNode listType = list.getType();

        GenericsType[] genericsTypes = listType.getGenericsTypes();
        if (!asBoolean(genericsTypes)
                || (genericsTypes.length == 1 && genericsTypes[0].isPlaceholder())) {
            // maybe infer the element type
            List<ClassNode> expressionTypes = list.getExpressions().stream()
                .filter(e -> !isNullConstant(e)).map(this::getType).collect(Collectors.toList());
            if (!expressionTypes.isEmpty()) {
                ClassNode subType = lowestUpperBound(expressionTypes);
                genericsTypes = new GenericsType[]{new GenericsType(wrapTypeIfNecessary(subType))};
            } else { // GROOVY-11028
                GenericsType[] typeVars = ArrayList_TYPE.getGenericsTypes();
                Map<GenericsTypeName, GenericsType> spec = extractGenericsConnectionsFromArguments(
                    typeVars, Parameter.EMPTY_ARRAY, ArgumentListExpression.EMPTY_ARGUMENTS, null);
                genericsTypes = applyGenericsContext(spec, typeVars);
            }
            listType = ArrayList_TYPE.getPlainNodeReference();
            listType.setGenericsTypes(genericsTypes);
        }

        return listType;
    }

    /**
     * Infers the static type of a map literal.
     */
    protected ClassNode inferMapExpressionType(final MapExpression map) {
        ClassNode mapType = map.getType();

        GenericsType[] genericsTypes = mapType.getGenericsTypes();
        if (!asBoolean(genericsTypes)
                || (genericsTypes.length == 2 && genericsTypes[0].isPlaceholder() && genericsTypes[1].isPlaceholder())) {
            // maybe infer the entry type
            List<MapEntryExpression> entryExpressions = map.getMapEntryExpressions();
            int nExpressions = entryExpressions.size();
            if (nExpressions != 0) {
                ClassNode keyType;
                ClassNode valueType;
                List<ClassNode> keyTypes = new ArrayList<>(nExpressions);
                List<ClassNode> valueTypes = new ArrayList<>(nExpressions);
                for (MapEntryExpression entryExpression : entryExpressions) {
                    valueType = getType(entryExpression.getValueExpression());
                    if (!(entryExpression.getKeyExpression() instanceof SpreadMapExpression)) {
                        keyType = getType(entryExpression.getKeyExpression());
                    } else { // GROOVY-7247
                        valueType = GenericsUtils.parameterizeType(valueType, MAP_TYPE);
                        keyType = getCombinedBoundType(valueType.getGenericsTypes()[0]);
                        valueType = getCombinedBoundType(valueType.getGenericsTypes()[1]);
                    }
                    keyTypes.add(keyType);
                    valueTypes.add(valueType); // TODO: skip null value
                }
                keyType = lowestUpperBound(keyTypes);
                valueType = lowestUpperBound(valueTypes);
                genericsTypes = new GenericsType[]{new GenericsType(wrapTypeIfNecessary(keyType)), new GenericsType(wrapTypeIfNecessary(valueType))};
            } else { // GROOVY-11028
                GenericsType[] typeVars = LinkedHashMap_TYPE.getGenericsTypes();
                Map<GenericsTypeName, GenericsType> spec = extractGenericsConnectionsFromArguments(
                    typeVars, Parameter.EMPTY_ARRAY, ArgumentListExpression.EMPTY_ARGUMENTS, null);
                genericsTypes = applyGenericsContext(spec, typeVars);
            }
            mapType = LinkedHashMap_TYPE.getPlainNodeReference();
            mapType.setGenericsTypes(genericsTypes);
        }

        return mapType;
    }

    /**
     * If a method call returns a parameterized type, then perform additional
     * inference on the return type, so that the type gets actual type arguments.
     * For example, the method {@code Arrays.asList(T...)} is parameterized with
     * {@code T}, which can be deduced type arguments or call arguments.
     *
     * @param method            the method node
     * @param arguments         the method call arguments
     * @param receiver          the object expression type
     */
    protected ClassNode inferReturnTypeGenerics(final ClassNode receiver, final MethodNode method, final Expression arguments) {
        return inferReturnTypeGenerics(receiver, method, arguments, null);
    }

    /**
     * If a method call returns a parameterized type, then perform additional
     * inference on the return type, so that the type gets actual type arguments.
     * For example, the method {@code Arrays.asList(T...)} is parameterized with
     * {@code T}, which can be deduced type arguments or call arguments.
     *
     * @param method            the method node
     * @param arguments         the method call arguments
     * @param receiver          the object expression type
     * @param explicitTypeHints type arguments (optional), for example {@code Collections.<String>emptyList()}
     */
    protected ClassNode inferReturnTypeGenerics(final ClassNode receiver, final MethodNode method, final Expression arguments, final GenericsType[] explicitTypeHints) {
        if (receiver != null && isObjectGetClass(method)) {
            return getClassType(receiver);
        }

        ClassNode returnType = method.isConstructor() ? method.getDeclaringClass() : method.getReturnType();
        if (!GenericsUtils.hasUnresolvedGenerics(returnType)) {
            // GROOVY-7538: replace "Type<?>" with "Type<? extends/super X>" for any "Type<T extends/super X>"
            if (getGenericsWithoutArray(returnType) != null) returnType = boundUnboundedWildcards(returnType);

            return returnType;
        }

        if (method instanceof ExtensionMethodNode) {
            ArgumentListExpression args = getExtensionArguments(receiver, method, arguments);
            MethodNode extension = ((ExtensionMethodNode) method).getExtensionMethodNode();
            return inferReturnTypeGenerics(receiver, extension, args, explicitTypeHints);
        }

        return inferGenericsOfCall(receiver, method, arguments, explicitTypeHints, returnType);
    }

    /**
     * Resolves the type parameters in a type of the method's signature, its return type or a parameter type,
     * from the receiver, the type arguments and the arguments of a call.
     */
    private ClassNode inferGenericsOfCall(final ClassNode receiver, final MethodNode method, final Expression arguments, final GenericsType[] explicitTypeHints, ClassNode type) {
        if (method instanceof ExtensionMethodNode) {
            ArgumentListExpression args = getExtensionArguments(receiver, method, arguments);
            MethodNode extension = ((ExtensionMethodNode) method).getExtensionMethodNode();
            return inferGenericsOfCall(receiver, extension, args, explicitTypeHints, type);
        }

        Map<GenericsTypeName, GenericsType> context = method.isStatic() || method.isConstructor()
                                            ? null : extractPlaceHoldersVisibleToDeclaration(receiver, method, arguments);
        GenericsType[] methodGenericTypes = method.isConstructor() ? method.getDeclaringClass().getGenericsTypes() : applyGenericsContext(context, method.getGenericsTypes());

        // 1) resolve type parameters of method and 2) of method's enclosing context, in one pass:
        // a type argument from the call may name a type variable of the caller that has the same
        // name as one of the receiver's type parameters, such as T of "<T> m(Class<T> t) { c.asSubclass(t) }"

        boolean erase = context != null && isRawType(receiver) && !type.isGenericsPlaceHolder() && !type.isArray()
                && mentionsTypeParameterWithRawBound(type, receiver); // JLS 4.8: the erasure, not a raw bound
        Map<GenericsTypeName, GenericsType> resolvedPlaceholders = context != null ? new HashMap<>(context) : new HashMap<>();
        if (methodGenericTypes != null) {
            Map<GenericsTypeName, GenericsType> methodPlaceholders = new HashMap<>();
            for (GenericsType gt : methodGenericTypes) methodPlaceholders.put(new GenericsTypeName(gt.getName()), gt);
            applyGenericsConnections(extractGenericsConnectionsFromArguments(methodGenericTypes, Arrays.stream(method.getParameters()).map(param ->
                new Parameter(applyGenericsContext(context, param.getType()), param.getName())
            ).toArray(Parameter[]::new), arguments, explicitTypeHints), methodPlaceholders);
            resolvedPlaceholders.putAll(methodPlaceholders);
        }
        type = applyGenericsContext(resolvedPlaceholders, type);

        if (context != null && (erase || (isRawType(receiver) && GenericsUtils.hasUnresolvedGenerics(type)))) {
            type = type.getPlainNodeReference(); // GROOVY-10049: not "Stream<E>" for raw type
        }

        // 3) resolve bounds of type parameters from calling context

        type = applyGenericsContext(extractGenericsParameterMapOfThis(typeCheckingContext), type);

        return type;
    }

    private static boolean isObjectGetClass(final MethodNode method) {
        return "getClass".equals(method.getName()) && method.getParameters().length == 0 && isObjectType(method.getDeclaringClass());
    }

    /**
     * JLS 4.3.2: the type of {@code e.getClass()} is {@code Class<? extends |T|>}, where
     * {@code T} is the static type of {@code e}.
     */
    private static ClassNode getClassType(final ClassNode receiver) {
        ClassNode erasure = erasureOf(receiver);
        if (isPrimitiveType(erasure)) erasure = getWrapper(erasure); // the value is boxed
        return GenericsUtils.makeClassSafe0(CLASS_Type, GenericsUtils.buildWildcardType(erasure));
    }

    /**
     * The erasure of a type (JLS 4.6): a type variable or an intersection is replaced by its
     * leftmost bound and type arguments are dropped, including those of an enclosing type and
     * of an array's component type. The result is a raw type, as if written without type
     * arguments in source.
     */
    private static ClassNode erasureOf(final ClassNode type) {
        if (type.isArray()) return erasureOf(type.getComponentType()).makeArray();
        if (type instanceof IntersectionTypeClassNode intersection) return erasureOf(intersection.getComponents()[0]);
        ClassNode erasure = GenericsUtils.erasure(type);
        if (!isPrimitiveType(erasure)) {
            erasure.setUsingGenerics(false);
            erasure.setOuterClassType(null); // Outer<T>.Inner erases to Outer.Inner
        }
        return erasure;
    }

    /**
     * Resolves type parameters declared by method from type or call arguments.
     */
    private Map<GenericsTypeName, GenericsType> extractGenericsConnectionsFromArguments(final GenericsType[] methodGenericTypes, final Parameter[] parameters, final Expression arguments, final GenericsType[] explicitTypeHints) {
        Map<GenericsTypeName, GenericsType> resolvedPlaceholders = new HashMap<>();

        if (asBoolean(explicitTypeHints)) { // resolve type parameters from type arguments
            int n = methodGenericTypes.length;
            if (n == explicitTypeHints.length) {
                for (int i = 0; i < n; i += 1) {
                    resolvedPlaceholders.put(new GenericsTypeName(methodGenericTypes[i].getName()), explicitTypeHints[i]);
                }
            }
        } else if (parameters.length > 0) { // resolve type parameters from call arguments
            List<Expression> expressions = InvocationWriter.makeArgumentList(arguments).getExpressions();
            boolean isVargs = isVargs(parameters);
            int nArguments = expressions.size();
            int nParams = parameters.length;

            if (isVargs ? nArguments >= nParams - 1 : nArguments == nParams) {
                for (int i = 0; i < nArguments; i += 1) {
                    Expression argument = expressions.get(i);
                    if (isNullConstant(argument)) continue; // GROOVY-9984: skip
                    ClassNode argumentType = getDeclaredOrInferredType(argument);
                    ClassNode paramType = parameters[Math.min(i, nParams - 1)].getType();

                    if (GenericsUtils.hasUnresolvedGenerics(paramType)) {
                        // if supplying array param with multiple arguments or single non-array argument, infer using element type
                        if (isVargs && (i >= nParams || (i == nParams - 1 && (nArguments > nParams || !argumentType.isArray())))) {
                            paramType = paramType.getComponentType();
                        }

                        Map<GenericsTypeName, GenericsType> connections = new HashMap<>();

                        if ((argument instanceof ClosureExpression || argument instanceof MethodPointerExpression) && isSAMType(paramType)) {
                            // target type information
                            Tuple2<ClassNode[], ClassNode> samParamsAndReturnType = GenericsUtils.parameterizeSAM(paramType);
                            ClassNode[] q = samParamsAndReturnType.getV1();

                            // source type information
                            ClassNode returnType = isClosureWithType(argumentType)
                                    ? getCombinedBoundType(argumentType.getGenericsTypes()[0])
                                        : wrapTypeIfNecessary(getInferredReturnType(argument));
                            ClassNode[] p;
                            if (argument instanceof ClosureExpression closure) {
                                p = extractTypesFromParameters(getParametersSafe(closure));
                            } else { // argument instanceof MethodPointerExpression
                                List<MethodNode> candidates = argument.getNodeMetaData(MethodNode.class);
                                if (candidates != null && !candidates.isEmpty()) {
                                    MethodPointerExpression methodPointer = (MethodPointerExpression) argument;
                                    p = collateMethodReferenceParameterTypes(methodPointer, candidates.get(0));
                                    if (p.length > 0 && GenericsUtils.hasUnresolvedGenerics(returnType)) {
                                        // GROOVY-11241: implicit receiver for "Optional::get" is resolved
                                        if (!candidates.get(0).isStatic() && isClassClassNodeWrappingConcreteType(getType(methodPointer.getExpression()))) {
                                            extractGenericsConnections(connections, q[0], p[0].redirect());
                                        }
                                        // a variadic parameter that is given one value, not an array, takes it as an element
                                        ClassNode[] given = argument.getNodeMetaData(CLOSURE_ARGUMENTS);
                                        int last = p.length - 1;
                                        if (p.length == q.length && p[last].isArray() && given != null && given.length == q.length && given[last] != null
                                                && !given[last].isArray() && !GenericsUtils.hasUnresolvedGenerics(given[last])) {
                                            p = p.clone();
                                            p[last] = p[last].getComponentType();
                                        }
                                        for (int j = 0; j < q.length; j += 1) {
                                            // SAM parameters are like arguments in this case
                                            extractGenericsConnections(connections, q[j], p[j]);
                                        }
                                        // convert the method's generics into the SAM's generics
                                        returnType = applyGenericsContext(connections, returnType);
                                        p          = applyGenericsContext(connections, p         );

                                        connections.clear();
                                    }
                                } else {
                                    p = ClassNode.EMPTY_ARRAY;
                                }
                            }

                            // parameters and return type correspond to the SAM's
                            for (int j = 0; j < p.length && j < q.length; j += 1) {
                                if (!isDynamicTyped(p[j]))
                                    // GROOVY-10054, GROOVY-10699, GROOVY-10749, et al.
                                    extractGenericsConnections(connections, wrapTypeIfNecessary(p[j]), q[j]);
                            }
                            extractGenericsConnections(connections, returnType, samParamsAndReturnType.getV2());
                        } else {
                            extractGenericsConnections(connections, applyKnownTypeArgs(argumentType, paramType), paramType);
                        }

                        connections.forEach((gtn, gt) -> resolvedPlaceholders.merge(gtn, gt, (gt1, gt2) -> {
                            // GROOVY-10339, GROOVY-11616: incorporate another type witness
                            return getCombinedGenericsType(gt1, gt2);
                        }));
                    }
                }
            }

            // in case of "<T, U extends Type<T>>", we can learn about "T" from a resolved "U"
            extractGenericsConnectionsForBoundTypes(methodGenericTypes, resolvedPlaceholders);
        }

        for (GenericsType gt : methodGenericTypes) {
            // GROOVY-8409, GROOVY-10067, et al.: provide "no type witness" mapping for param
            resolvedPlaceholders.computeIfAbsent(new GenericsTypeName(gt.getName()), gtn -> {
                ClassNode hash = ClassHelper.makeWithoutCaching("#" + gt.getName());
                hash.setRedirect(getCombinedBoundType(gt));
                hash.setGenericsPlaceHolder(true);

                GenericsType gtx = new GenericsType(hash, applyGenericsContext(resolvedPlaceholders, gt.getUpperBounds()), null);
                gtx.putNodeMetaData(GenericsType.class, gt);
                gtx.setResolved(true);
                return gtx;
            });
        }

        return resolvedPlaceholders;
    }

    /**
     * For an expression like "list.stream().collect(Collectors.toSet())" the
     * return type is dependent on the return type of {@code toSet} which can
     * be partially resolved from the receiver type {@code Stream<SomeType>}.
     * <p>
     * {@code Collector<#T,?,Set<#T>> -> Collector<SomeType,?,Set<SomeType>>}
     *
     * @see #adjustForTargetType(ClassNode,ClassNode)
     */
    private static ClassNode applyKnownTypeArgs(final ClassNode sourceType, final ClassNode targetType) {
        ClassNode resultType = wrapTypeIfNecessary(sourceType);

        if (!targetType.isGenericsPlaceHolder()) {
            // GROOVY-11615: receiver type arguments from target type
            var spec = new HashMap<GenericsTypeName, GenericsType>();
            extractGenericsConnections(spec, targetType, sourceType);

            for (var iter = spec.entrySet().iterator(); iter.hasNext(); ) {
                var entry = iter.next();
                var value = entry.getValue();
                if (!entry.getKey().getName().startsWith("#") // type that requires target information
                        || GenericsUtils.hasUnresolvedGenerics(GenericsUtils.makeClassSafe0(CLASS_Type, value))) {
                    iter.remove();
                } else if (value.getLowerBound() != null) {
                    entry.setValue(new GenericsType(value.getLowerBound()));
                }
            }

            resultType = applyGenericsContext(spec, resultType);
        }

        return resultType;
    }

    /**
     * Given method call like "m(Collections.emptyList())", the type of the call
     * argument is {@code List<T>} without explicit type arguments. Now, knowing
     * the method target of "m", {@code T} could be resolved.
     */
    private void resolvePlaceholdersFromImplicitTypeHints(final ClassNode[] actuals, final ArgumentListExpression argumentList, final Parameter[] parameterArray) {
        int np = parameterArray.length;
        for (int i = 0, n = actuals.length; np > 0 && i < n; i += 1) {
            Parameter p = parameterArray[Math.min(i, np - 1)];
            ClassNode pt = p.getOriginType(), at = actuals[i];
            if (!isUsingGenericsOrIsArrayUsingGenerics(pt)) continue;
            if (i >= (np - 1) && pt.isArray() && !at.isArray()) pt = pt.getComponentType();

            var a = argumentList.getExpression(i);

            if (a instanceof ListExpression) {
                actuals[i] = getLiteralResultType(pt, at, ArrayList_TYPE);
            } else if (a instanceof MapExpression) {
                actuals[i] = getLiteralResultType(pt, at, LinkedHashMap_TYPE);
            } else if (a instanceof ConstructorCallExpression) {
                inferDiamondType((ConstructorCallExpression) a, pt); // GROOVY-8974, GROOVY-9983, GROOVY-10086, GROOVY-10890, et al.
            } else if (a instanceof TernaryExpression && at.getGenericsTypes() != null && at.getGenericsTypes().length == 0) {
                // GROOVY-9983: double diamond scenario -- "m(flag ? new Type<>(...) : new Type<>(...))"
                typeCheckingContext.pushEnclosingBinaryExpression(assignX(varX(p), a, a));
                a.visit(this); // re-visit with target type witness
                typeCheckingContext.popEnclosingBinaryExpression();
                actuals[i] = getType(a);
            }

            // a generic call or spread expression takes its type from the parameter, as from an assignment target
            if (!GenericsUtils.hasUnresolvedGenerics(pt) && !GenericsUtils.hasUnresolvedGenerics(at)) {
                ClassNode wrapped = wrapTypeIfNecessary(at);
                if (hasIncompatibleGenerics(pt, wrapped) && isTypedByTarget(pt, wrapped, a)) {
                    a.setNodeMetaData(TARGET_TYPED, pt);
                    actuals[i] = pt;
                    continue;
                }
            }

            // check for method call without type arguments, with a known target
            if (!(a instanceof MethodCall) || (a instanceof MethodCallExpression
                    && ((MethodCallExpression) a).isUsingGenerics())) continue;
            MethodNode aNode = a.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
            if (aNode == null || aNode.getGenericsTypes() == null) continue;

            // and unknown generics
            if (!GenericsUtils.hasUnresolvedGenerics(at)) continue;

            while (!at.equals(pt) && !isObjectType(at) && !isGenericsPlaceHolderOrArrayOf(at) && !isGenericsPlaceHolderOrArrayOf(pt)) {
                at = applyGenericsContext(GenericsUtils.extractPlaceholders(at), getNextSuperClass(at, pt));
            }

            // try to resolve placeholder(s) in argument type using parameter type

            Map<GenericsTypeName, GenericsType> linked = new HashMap<>();
            Map<GenericsTypeName, GenericsType> source = GenericsUtils.extractPlaceholders(at);
            Map<GenericsTypeName, GenericsType> target = GenericsUtils.extractPlaceholders(pt);

            if (at.isGenericsPlaceHolder()) // GROOVY-10482: call argument via "def <T> T m()"
                target.put(new GenericsTypeName(at.getUnresolvedName()), pt.asGenericsType());

            // connect E:T from source to E:Type from target
            for (GenericsType placeholder : aNode.getGenericsTypes()) {
                for (Map.Entry<GenericsTypeName, GenericsType> e : source.entrySet()) {
                    if (e.getValue().getNodeMetaData(GenericsType.class) == placeholder) {
                        GenericsType gt = target.get(e.getKey());
                        // skip "f(g())" for "f(T<String>)" and "<U extends Number> U g()"
                        if (gt != null && isAssignableTo(gt.getType(), placeholder.getType())) {
                            linked.put(new GenericsTypeName(e.getValue().getName()), gt);
                        }
                        break;
                    }
                }
            }

            actuals[i] = applyGenericsContext(linked, at);
        }
    }

    private static void extractGenericsConnectionsForBoundTypes(final GenericsType[] spec, final Map<GenericsTypeName, GenericsType> target) {
        if (spec.length < 2) return;
        Map<GenericsTypeName, GenericsType> outer = new HashMap<>();
        for (GenericsType tp : spec) {
            ClassNode[] bounds = tp.getUpperBounds();
            if (bounds == null || bounds.length == 0) continue;

            GenericsTypeName key = new GenericsTypeName(tp.getName());
            GenericsType value = target.get(key); // look for specific resolved type
            if (value == null || value.isPlaceholder() || value.isWildcard()) continue;

            Map<GenericsTypeName, GenericsType> inner = new HashMap<>();
            for (ClassNode bound : bounds) {
                extractGenericsConnections(inner,value.getType(),bound);
            }
            inner.forEach((k, v) -> outer.merge(k, v, StaticTypeCheckingSupport::getCombinedGenericsType)); // GROOVY-5893
        }
        outer.forEach(target::putIfAbsent);
    }

    /**
     * Returns the type named by {@code Type::name}, or by {@code this::name} in a static context.
     */
    private static ClassNode typeReference(final Expression expression) {
        if (expression instanceof ClassExpression) return expression.getType();
        if (isThisExpression(expression)) {
            ClassNode type = expression.getNodeMetaData(INFERRED_TYPE);
            if (type != null && isClassClassNodeWrappingConcreteType(type)) return type.getGenericsTypes()[0].getType();
        }
        return null;
    }

    private static ClassNode[] collateMethodReferenceParameterTypes(final MethodPointerExpression source, final MethodNode target) {
        Parameter[] params;

        if (target instanceof ExtensionMethodNode && !((ExtensionMethodNode) target).isStaticExtension()) {
            params = ((ExtensionMethodNode) target).getExtensionMethodNode().getParameters();
        } else if (!target.isStatic() && typeReference(source.getExpression()) != null) {
            ClassNode thisType = typeReference(source.getExpression());
            // there is an implicit parameter for "String::length"
            int n = target.getParameters().length;
            params = new Parameter[n + 1];
            params[0] = new Parameter(thisType, "");
            System.arraycopy(target.getParameters(), 0, params, 1, n);
        } else {
            params = target.getParameters();
            // GROOVY-10974, GROOVY-10975: propagate type args
            if (!target.isStatic() && target.getDeclaringClass().getGenericsTypes() != null) {
                ClassNode objectExprType = source.getExpression().getNodeMetaData(INFERRED_TYPE);
                if (objectExprType == null && source.getExpression() instanceof VariableExpression) {
                    Variable variable = ((VariableExpression) source.getExpression()).getAccessedVariable();
                    if (variable instanceof ASTNode) objectExprType = ((ASTNode) variable).getNodeMetaData(INFERRED_TYPE);
                }
                if (objectExprType == null) objectExprType = source.getExpression().getType();
                var spec = extractPlaceHolders(objectExprType, target.getDeclaringClass());
                return applyGenericsContext(spec, extractTypesFromParameters(params));
            }
        }

        return extractTypesFromParameters(params);
    }

    private ClassNode getDeclaredOrInferredType(final Expression expression) {
        ClassNode declaredOrInferred;
        // in case of "T t = new ExtendsOrImplementsT()", return T for the expression type
        if (expression instanceof Variable && !((Variable) expression).isDynamicTyped()) {
            declaredOrInferred = getOriginalDeclarationType(expression); // GROOVY-9996
        } else {
            declaredOrInferred = getType(expression);
        }
        // GROOVY-10011: apply instanceof constraints to either option
        return getInferredTypeFromTempInfo(expression, declaredOrInferred);
    }

    private static class ExtensionMethodDeclaringClass {
    }

    private static ArgumentListExpression getExtensionArguments(final ClassNode receiver, final MethodNode method, final Expression arguments) {
        VariableExpression self = varX("$self", receiver); // implicit first argument
        self.putNodeMetaData(ExtensionMethodDeclaringClass.class, method.getDeclaringClass());

        ArgumentListExpression args = new ArgumentListExpression();
        args.addExpression(self);
        if (arguments instanceof TupleExpression) {
            for (Expression argument : (TupleExpression) arguments) {
                args.addExpression(argument);
            }
        } else {
            args.addExpression(arguments);
        }
        return args;
    }

    private static boolean isDefaultExtension(final MethodNode method) {
        return method instanceof ExtensionMethodNode && ((ExtensionMethodNode) method).getExtensionMethodNode().getDeclaringClass().equals(DGM_CLASSNODE);
    }

    private static Map<GenericsTypeName, GenericsType> extractPlaceHoldersVisibleToDeclaration(final ClassNode receiver, final MethodNode method, final Expression argument) {
        if (method.isStatic() || (method.isConstructor() && !asBoolean(receiver.getGenericsTypes()))) {
            return new HashMap<>();
        }
        ClassNode declaring = method.getDeclaringClass();
        if (argument instanceof TupleExpression) { // resolve extension method class
            List<Expression> arguments = ((TupleExpression) argument).getExpressions();
            if (!arguments.isEmpty()) {
                ClassNode cn = arguments.get(0).getNodeMetaData(ExtensionMethodDeclaringClass.class);
                if (cn != null)
                    declaring = cn;
            }
        }
        ClassNode outer = receiver.getOuterClassType();
        if (outer == null && argument instanceof VariableExpression vexp && vexp.getOriginType() != null) {
            outer = vexp.getOriginType().getOuterClassType();
        }
        return StaticTypeCheckingSupport.extractPlaceHoldersVisibleToDeclaration(receiver, method, declaring, outer);
    }

    /**
     * Validates a chosen method against its generic constraints and reports failures.
     */
    protected boolean typeCheckMethodsWithGenericsOrFail(final ClassNode receiver, final ClassNode[] arguments, final MethodNode candidateMethod, final Expression location) {
        if (!typeCheckMethodsWithGenerics(receiver, arguments, candidateMethod)) {
            ClassNode r = receiver;
            ClassNode[] at = arguments;
            MethodNode m = candidateMethod;
            if (candidateMethod instanceof ExtensionMethodNode) {
                m = ((ExtensionMethodNode) candidateMethod).getExtensionMethodNode();
                r = m.getDeclaringClass();
                at = new ClassNode[arguments.length + 1];
                at[0] = receiver; // object expression is first argument
                System.arraycopy(arguments, 0, at, 1, arguments.length);
            } else {
                r = wrapTypeIfNecessary(r); // GROOVY-11383
            }
            Map<GenericsTypeName, GenericsType> spec = extractPlaceHoldersVisibleToDeclaration(r, m, null);
            GenericsType[] gt = applyGenericsContext(spec, m.getGenericsTypes()); // class params in bounds
            GenericsUtils.extractPlaceholders(GenericsUtils.makeClassSafe0(OBJECT_TYPE, gt), spec);

            Parameter[] parameters = m.getParameters();
            ClassNode[] paramTypes = new ClassNode[parameters.length];
            for (int i = 0, n = parameters.length; i < n; i += 1) {
                paramTypes[i] = fullyResolveType(parameters[i].getType(), spec);
                // GROOVY-10010: check for List<String> parameter and ["foo","$bar"] argument
                if (i < at.length && hasGStringStringError(paramTypes[i], at[i], location)) {
                    return false;
                }
            }

            addStaticTypeError("Cannot call " + (gt == null ? "" : GenericsUtils.toGenericTypesString(gt)) +
                    prettyPrintTypeName(r) + "#" + toMethodParametersString(m.getName(), paramTypes) + " with arguments " + formatArgumentList(at)
                    + declaredTypeHint(location, at.length - arguments.length, at, paramTypes), location);
            return false;
        }
        return true;
    }

    /**
     * A hint for a failed call that passes a variable declared with {@code def} or {@code var}
     * whose initializer would be typed by the parameter, had the variable been declared with
     * the type of the parameter.
     */
    private String declaredTypeHint(final Expression call, final int offset, final ClassNode[] argumentTypes, final ClassNode[] parameterTypes) {
        if (!(call instanceof MethodCall)) return "";
        List<Expression> arguments = InvocationWriter.makeArgumentList(((MethodCall) call).getArguments()).getExpressions();
        for (int i = 0, n = arguments.size(); i < n && i + offset < argumentTypes.length && i + offset < parameterTypes.length; i += 1) {
            if (!(arguments.get(i) instanceof VariableExpression argument)
                    || !(argument.getAccessedVariable() instanceof VariableExpression variable)) continue;
            Expression initializer = variable.getNodeMetaData(DEF_INITIALIZER);
            ClassNode parameterType = parameterTypes[i + offset];
            ClassNode argumentType = wrapTypeIfNecessary(argumentTypes[i + offset]);
            if (initializer == null || GenericsUtils.hasUnresolvedGenerics(parameterType)
                    || !argumentType.equals(wrapTypeIfNecessary(getType(initializer)))) continue;
            if (hasIncompatibleGenerics(parameterType, argumentType) && isTypedByTarget(parameterType, argumentType, initializer)) {
                return ". Declare variable " + variable.getName() + " as " + prettyPrintType(parameterType) + " to pass it";
            }
        }
        return "";
    }

    /**
     * Formats an argument-type list for diagnostics.
     */
    protected static String formatArgumentList(final ClassNode[] nodes) {
        if (nodes == null || nodes.length == 0) return "[]";

        StringJoiner joiner = new StringJoiner(", ", "[", "]");
        for (ClassNode node : nodes) {
            joiner.add(prettyPrintType(node));
        }
        return joiner.toString();
    }

    private static void putSetterInfo(final Expression exp, final SetterInfo info) {
        exp.putNodeMetaData(SetterInfo.class, info);
    }

    private static SetterInfo removeSetterInfo(final Expression exp) {
        Object nodeMetaData = exp.getNodeMetaData(SetterInfo.class);
        if (nodeMetaData != null) {
            exp.removeNodeMetaData(SetterInfo.class);
            return (SetterInfo) nodeMetaData;
        }
        return null;
    }

    /** {@inheritDoc} */
    @Override
    public void addError(final String msg, final ASTNode node) {
        Long err = (((long) node.getLineNumber()) << 32) + node.getColumnNumber();
        if ((DEBUG_GENERATED_CODE && node.getLineNumber() < 0) || !typeCheckingContext.reportedErrors.contains(err)) {
            SourceUnit source = getSourceUnit();
            ErrorCollector sourceCollector = source.getErrorCollector();
            ErrorCollector collector = typeCheckingContext.getErrorCollector();
            if (collector == null) {
                collector = sourceCollector;
            }
            if (collector == null) {
                return;
            }
            Message message = Message.create(new SyntaxException(msg + '\n', node), source);
            // GROOVY-12306: only the source unit's own collector enforces the error tolerance.
            // The temporary collectors pushed for speculative checks must never bail out, as
            // their errors are routinely discarded once a candidate is ruled in or out.
            if (collector == sourceCollector) {
                collector.addError(message);
            } else {
                collector.addErrorAndContinue(message);
            }
            typeCheckingContext.reportedErrors.add(err);
        }
    }

    /**
     * Reports a static type checking error for the supplied node.
     */
    protected void addStaticTypeError(final String msg, final ASTNode node) {
        if (node.getColumnNumber() > 0 && node.getLineNumber() > 0) {
            addError(StaticTypesTransformation.STATIC_ERROR_PREFIX + msg, node);
        } else if (DEBUG_GENERATED_CODE) { // if not debug, ignore errors which are related to unknown source locations (generated code)
            addError(StaticTypesTransformation.STATIC_ERROR_PREFIX + "Error in generated code [" + node.getText() + "] - " + msg, node);
        }
    }

    /**
     * Reports that no matching method or constructor could be found for the call.
     */
    protected void addNoMatchingMethodError(final ClassNode receiver, final String name, ClassNode[] args, final Expression exp) {
        addNoMatchingMethodError(receiver, name, args, (ASTNode)exp);
    }

    /**
     * Reports that no matching method or constructor could be found for the call.
     */
    protected void addNoMatchingMethodError(final ClassNode receiver, final String name, ClassNode[] args, final ASTNode origin) {
        if (origin != null) errorRecoveryNodes.add(origin);
        if (addSharedVariableError(origin, "<init>".equals(name) ? "the constructor " + prettyPrintTypeName(receiver) + toMethodParametersString("", args)
                : "the method " + toMethodParametersString(name, args), false, !receiver.getMethods(name).isEmpty())) return;
        String classifier;
        String descriptor;
        if ("<init>".equals(name)) {
            classifier = "constructor";
            // remove implicit agruments [String, int] from enum constant construction
            if (receiver.isEnum() && args.length >= 2) args = Arrays.copyOfRange(args, 2, args.length);
            descriptor = prettyPrintTypeName(receiver) + toMethodParametersString("", args); // type is name
        } else {
            classifier = "method";
            descriptor = prettyPrintTypeName(wrapTypeIfNecessary(receiver)) + "#" + toMethodParametersString(name, args);
            if (isClassClassNodeWrappingConcreteType(receiver)) { ClassNode t = receiver.getGenericsTypes()[0].getType();
                descriptor += " or static method " + prettyPrintTypeName(t) + "#" + toMethodParametersString(name, args);
            }
        }
        addStaticTypeError("Cannot find matching " + classifier + " " + descriptor + ". Please check if the declared type is correct and if the method exists.", origin);
    }

    /**
     * Reports that method resolution remained ambiguous after filtering.
     */
    protected void addAmbiguousErrorMessage(final List<MethodNode> foundMethods, final String name, final ClassNode[] args, final Expression expr) {
        if (expr != null) errorRecoveryNodes.add(expr);
        if (addSharedVariableError(expr, "the method " + toMethodParametersString(name, args), true, true)) return;
        addStaticTypeError("Reference to method is ambiguous. Cannot choose between " + prettyPrintMethodList(foundMethods), expr);
    }

    /**
     * Reports that categories cannot be used under static type checking.
     */
    protected void addCategoryMethodCallError(final Expression call) {
        addStaticTypeError("Due to their dynamic nature, usage of categories is not possible with static type checking active. Consider using an extension module, which is compatible with static type checking", call);
    }

    /**
     * Reports an incompatible assignment between the supplied types.
     */
    protected void addAssignmentError(final ClassNode leftType, final ClassNode rightType, final Expression expression) {
        addStaticTypeError("Cannot assign value of type " + prettyPrintValueType(rightType, expression) + " to variable of type " + prettyPrintType(leftType), expression);
    }

    /**
     * Prints {@code type}. When {@code expression} is a call whose return type
     * is a type variable instantiated by a wildcard, names that capture
     * ({@code capture-of ? super java.lang.Integer}) instead of the upper
     * bound the checker uses. The bound stays the type that was checked.
     */
    private String prettyPrintValueType(final ClassNode type, final Expression expression) {
        String capture = captureOfReturnType(expression);
        return capture != null ? capture : prettyPrintType(type);
    }

    private String captureOfReturnType(final Expression expression) {
        Expression value = expression;
        if (value instanceof BinaryExpression binary && isAssignment(binary.getOperation().getType())) {
            value = binary.getRightExpression();
        }
        Expression receiverExpression = null;
        if (value instanceof MethodCallExpression call) {
            receiverExpression = call.getObjectExpression();
        } else if (value instanceof PropertyExpression property) {
            receiverExpression = property.getObjectExpression();
        }
        if (receiverExpression == null) return null;

        MethodNode target = value.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        if (target == null || target instanceof ExtensionMethodNode || target.isStatic()) return null;
        ClassNode declaredReturn = target.getReturnType();
        if (declaredReturn == null || !declaredReturn.isGenericsPlaceHolder()) return null;
        ClassNode receiver = getType(receiverExpression);
        ClassNode declaring = target.getDeclaringClass();
        if (receiver == null || declaring == null) return null;
        if (!receiver.equals(declaring) && !implementsInterfaceOrIsSubclassOf(receiver, declaring)) return null;

        Map<GenericsTypeName, GenericsType> spec = extractPlaceHoldersVisibleToDeclaration(receiver, target, null);
        GenericsType witness = spec.get(new GenericsTypeName(declaredReturn.getUnresolvedName()));
        if (witness == null || !witness.isWildcard()) return null;
        return prettyPrintCapture(witness);
    }

    /**
     * Reports an unsupported prefix or postfix operation.
     */
    protected void addUnsupportedPreOrPostfixExpressionError(final Expression expression) {
        if (expression instanceof PostfixExpression) {
            addStaticTypeError("Unsupported postfix operation type [" + ((PostfixExpression) expression).getOperation() + "]", expression);
        } else if (expression instanceof PrefixExpression) {
            addStaticTypeError("Unsupported prefix operation type [" + ((PrefixExpression) expression).getOperation() + "]", expression);
        } else {
            throw new IllegalArgumentException("Method should be called with a PostfixExpression or a PrefixExpression");
        }
    }

    /**
     * Restricts type checking to the supplied method set.
     */
    public void setMethodsToBeVisited(final Set<MethodNode> methodsToBeVisited) {
        this.typeCheckingContext.methodsToBeVisited = methodsToBeVisited;
    }

    /**
     * Replays deferred checks that require information collected during the first pass.
     */
    public void performSecondPass() {
        for (SecondPassExpression<?> wrapper : typeCheckingContext.secondPassExpressions) {
            Expression expression = wrapper.getExpression();
            if (expression instanceof BinaryExpression) {
                Expression left = ((BinaryExpression) expression).getLeftExpression();
                if (left instanceof VariableExpression) {
                    Variable target = findTargetVariable((VariableExpression) left);
                    if (target instanceof VariableExpression) {
                        List<ClassNode> classNodes = typeCheckingContext.closureSharedVariablesAssignmentTypes.get(target);
                        if (classNodes != null && classNodes.size() > 1) {
                            ClassNode type = lowestUpperBound(classNodes);
                            String message = getOperationName(((BinaryExpression) expression).getOperation().getType());
                            if (message != null) {
                                List<MethodNode> methods = findMethodInSecondPass(wrapper, type, message, getType(((BinaryExpression) expression).getRightExpression()));
                                if (methods.isEmpty()) {
                                    String methSpec = toMethodParametersString(message, getType(((BinaryExpression) expression).getRightExpression()));
                                    String stcError = String.format("The closure shared variable \"%s\" has been assigned with various types and the method %s does not exist in the lowest upper bound of those types: %s", target.getName(), methSpec, prettyPrintTypeName(type));
                                    addStaticTypeError(stcError + ". In general, this style of variable reuse is a bad practice because the compiler cannot determine safely what is the type of the variable at the moment of the call in a multi-threaded context.", expression );
                                }
                            }
                        }
                    }
                }
            } else if (expression instanceof MethodCallExpression call) {
                Expression objectExpression = call.getObjectExpression();
                if (objectExpression instanceof VariableExpression) {
                    // this should always be the case, but adding a test is safer
                    Variable target = findTargetVariable((VariableExpression) objectExpression);
                    if (target instanceof VariableExpression) {
                        List<ClassNode> classNodes = typeCheckingContext.closureSharedVariablesAssignmentTypes.get(target);
                        if (classNodes != null && classNodes.size() > 1) {
                            ClassNode type = lowestUpperBound(classNodes);
                            MethodNode mct = call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
                            // we must check that such a method exists for the common type(s)
                            List<MethodNode> methods = findMethodInSecondPass(wrapper, type, mct.getName(), (ClassNode[]) wrapper.getData());
                            if (methods.size() != 1) {
                                String methSpec = toMethodParametersString(mct.getName(), extractTypesFromParameters(mct.getParameters()));
                                String stcError = String.format("The closure shared variable \"%s\" has been assigned with various types and the method %s does not exist in the lowest upper bound of those types: %s", target.getName(), methSpec, prettyPrintTypeName(type));
                                addStaticTypeError(stcError + ". In general, this style of variable reuse is a bad practice because the compiler cannot determine safely what is the type of the variable at the moment of the call in a multi-threaded context.", expression );
                            }
                        }
                    }
                }
            }
        }
        // give a chance to type checker extensions to throw errors based on information gathered afterwards
        extension.finish();
    }

    /**
     * Extracts the declared types of the supplied parameters.
     */
    protected static ClassNode[] extractTypesFromParameters(final Parameter[] parameters) {
        return Arrays.stream(parameters).map(Parameter::getType).toArray(ClassNode[]::new);
    }

    /**
     * Returns a wrapped type if, and only if, the provided class node is a primitive type.
     * This method differs from {@link ClassHelper#getWrapper(org.codehaus.groovy.ast.ClassNode)} as it will
     * return the same instance if the provided type is not a generic type.
     *
     * @return the wrapped type
     */
    protected static ClassNode wrapTypeIfNecessary(final ClassNode type) {
        return (type != null && isPrimitiveType(type) ? getWrapper(type) : type);
    }

    /**
     * Indicates whether {@code start} is {@code toBeChecked} or nested within it.
     */
    protected static boolean isClassInnerClassOrEqualTo(final ClassNode toBeChecked, final ClassNode start) {
        if (start == toBeChecked) return true;
        ClassNode outer = start.getOuterClass();
        if (outer != null) {
            return isClassInnerClassOrEqualTo(toBeChecked, outer);
        }
        return false;
    }

    private static boolean isNonStaticHelperMethod(final MethodNode method) {
        Parameter[] parameters = method.getParameters(); // check first param is "$self"
        if (parameters.length > 0 && parameters[0].getName().equals(Traits.THIS_OBJECT)) {
            return !method.getName().contains("$init$") && Traits.isTrait(method.getDeclaringClass().getOuterClass());
        }
        return false;
    }

    private static BinaryExpression assignX(final Expression lhs, final Expression rhs, final ASTNode pos) {
        BinaryExpression exp = (BinaryExpression) GeneralUtils.assignX(lhs, rhs);
        exp.setSourcePosition(pos);
        exp.setSynthetic(true);
        return exp;
    }

    //--------------------------------------------------------------------------
    // temporaryIfBranchTypeInformation support; migrate to TypeCheckingContext?

    /**
     * Stores information about types when <i>[objectExpression instanceof typeExpression]</i> is visited.
     *
     * @param objectExpression the expression to be checked against instanceof
     * @param typeExpression   the expression which represents the target type
     */
    protected void pushInstanceOfTypeInfo(final Expression objectExpression, final Expression typeExpression) {
        var tti = typeCheckingContext.peekTemporaryTypeInfo(extractTemporaryTypeInfoKey(objectExpression));
        ClassNode type = typeExpression.getType();
        tti.removeIf(type::isDerivedFrom); // x instanceof Number && x instanceof Integer; Number is redundant
        tti.add(type);
    }

    private void putNotInstanceOfTypeInfo(final Object key, final Collection<ClassNode> types) {
        Object notKey = key instanceof Object[] arr ? arr[1] : new Object[]{"!instanceof", key};
        var tti = typeCheckingContext.peekTemporaryTypeInfo(notKey);
        tti.addAll(types); // stash negative type(s)
    }

    private boolean optInstanceOfTypeInfo(final Expression expression, final ClassNode type) {
        var tti = typeCheckingContext.temporaryIfBranchTypeInformation.peek().get(extractTemporaryTypeInfoKey(expression));
        if (tti != null) { assert !tti.isEmpty();
            tti.add(type);
            ClassNode ut = newUnionTypeClassNode(tti);
            tti.clear();
            tti.add(ut);
            return true;
        }
        return false;
    }

    /**
     * GROOVY-11983: Whether the temporary type info captured while visiting {@code expr}
     * may be soundly inverted for the else branch of {@code if (expr) ... else ...} (or
     * the false branch of a ternary, or the surrounding scope after an early-returning
     * {@code if (expr) return}). Inversion is only sound when {@code !expr} pins down
     * the negation of every individual instanceof / !instanceof check inside it.
     * <p>
     * Only OR-like operators ({@code ||}, and {@code |} on booleans) preserve that
     * property — {@code !(L op R)} is equivalent to {@code !L && !R}, so each operand's
     * negation is pinned down. AND-like and XOR-like operators ({@code &&}, {@code &},
     * {@code ^}) do not: {@code !(L && R)} only requires <em>at least one</em> operand
     * to be false, so a {@code !instanceof} hidden inside one of them would otherwise
     * be unwrapped into a positive smart-cast in the else branch, producing an unsound
     * {@code checkcast} and a runtime ClassCastException.
     * <p>
     * A leading {@code NotExpression} is always invertible regardless of its operand:
     * {@code visitNotExpression} sign-flips the operand's tti on the way out, and the
     * else-branch inversion flips a second time, leaving entries that match the operand
     * being true — exactly the condition under which the else fires.
     */
    private static boolean canInvertNarrowingForElseBranch(final Expression expr) {
        // NotExpression extends BooleanExpression — must check before the BooleanExpression branch
        if (expr instanceof NotExpression) return true;
        if (expr instanceof BooleanExpression be) {
            return canInvertNarrowingForElseBranch(be.getExpression());
        }
        if (expr instanceof BinaryExpression be && getBooleanLiteralComparand(be) != null) { // "c == false" is "!c"
            return isNegatingComparison(be) || canInvertNarrowingForElseBranch(getBooleanLiteralComparand(be));
        }
        if (expr instanceof BinaryExpression be) {
            switch (be.getOperation().getType()) {
              case LOGICAL_AND:
              case BITWISE_AND:
              case BITWISE_XOR:
                // AND-like / XOR: !(L op R) doesn't pin down each operand's truth value
                return false;
              case LOGICAL_OR:
              case BITWISE_OR:
                // OR-like: !(L op R) <=> !L && !R, so recurse into both operands
                return canInvertNarrowingForElseBranch(be.getLeftExpression())
                    && canInvertNarrowingForElseBranch(be.getRightExpression());
              default:
                return true; // instanceof, ==, comparisons, etc.
            }
        }
        if (expr instanceof TernaryExpression te) {
            return canInvertNarrowingForElseBranch(te.getBooleanExpression().getExpression())
                && canInvertNarrowingForElseBranch(te.getTrueExpression())
                && canInvertNarrowingForElseBranch(te.getFalseExpression());
        }
        return true;
    }

    private static Expression stripParentheses(Expression expression) {
        while (expression instanceof BooleanExpression be && !(expression instanceof NotExpression)) {
            expression = be.getExpression();
        }
        return expression;
    }

    private static boolean isBinaryOperation(final Expression expression, final int... operations) {
        if (expression instanceof BinaryExpression be) {
            int op = be.getOperation().getType();
            for (int operation : operations) {
                if (op == operation) return true;
            }
        }
        return false;
    }

    /**
     * GROOVY-12000: If {@code expression} is a conjunction ({@code &&} or {@code &})
     * of negated instanceof checks -- {@code !(x instanceof T)} or {@code x !instanceof T} --
     * that all test the same variable or property, returns that variable's temporary type
     * info key and adds the tested types to {@code types} in source order; otherwise returns
     * null. Such a conjunction under a {@code !} is, by De Morgan, a disjunction of positive
     * checks: {@code !(!(x instanceof A) && !(x instanceof B))} narrows {@code x} to {@code A | B}.
     */
    private Object negatedInstanceOfConjunctionKey(final Expression expression, final List<ClassNode> types) {
        Expression expr = stripTrueComparisons(expression), negated = getNegatedOperand(expr);
        if (negated != null) {
            expr = stripTrueComparisons(negated);
            if (!isBinaryOperation(expr, KEYWORD_INSTANCEOF)) return null;
        } else if (isBinaryOperation(expr, LOGICAL_AND, BITWISE_AND)) {
            Object left = negatedInstanceOfConjunctionKey(((BinaryExpression) expr).getLeftExpression(), types);
            return left != null && left.equals(negatedInstanceOfConjunctionKey(((BinaryExpression) expr).getRightExpression(), types)) ? left : null;
        } else if (!isBinaryOperation(expr, COMPARE_NOT_INSTANCEOF)) {
            return null;
        }
        BinaryExpression check = (BinaryExpression) expr;
        types.add(check.getRightExpression().getType());
        return extractTemporaryTypeInfoKey(check.getLeftExpression());
    }

    /**
     * Computes the key to use for {@link TypeCheckingContext#temporaryIfBranchTypeInformation}.
     */
    protected Object extractTemporaryTypeInfoKey(final Expression expression) {
        return expression instanceof VariableExpression ? findTargetVariable((VariableExpression) expression) : expression.getText();
    }

    /**
     * A helper method which determines which receiver class should be used in error messages when a field or attribute
     * is not found. The returned type class depends on whether we have temporary type information available (due to
     * instanceof checks) and whether there is a single candidate in that case.
     *
     * @param expression the expression for which an unknown field has been found
     * @param type the type of the expression (used as fallback type)
     * @return if temporary information is available and there's only one type, returns the temporary type class
     * otherwise falls back to the provided type class.
     */
    protected ClassNode findCurrentInstanceOfClass(final Expression expression, final ClassNode type) {
        List<ClassNode> tempTypes = getTemporaryTypesForExpression(expression);
        if (tempTypes.size() == 1) return tempTypes.get(0);
        return type;
    }

    /**
     * Returns temporary narrowed types recorded for the supplied expression.
     */
    protected List<ClassNode> getTemporaryTypesForExpression(final Expression expression) {
        Object key = extractTemporaryTypeInfoKey(expression);
        List<ClassNode> tempTypes = typeCheckingContext.temporaryIfBranchTypeInformation.stream().flatMap(tti ->
            tti.getOrDefault(key, Collections.emptyList()).stream()
        ).collect(Collectors.toList());
        int i = tempTypes.lastIndexOf(VOID_TYPE);
        if (i != -1) { // assignment overwrites instanceof
            tempTypes = tempTypes.subList(i + 1, tempTypes.size());
        }
        return DefaultGroovyMethods.unique(tempTypes); // GROOVY-6429
    }

    private ClassNode getInferredTypeFromTempInfo(final Expression expression, final ClassNode expressionType) {
        if ((expression instanceof VariableExpression || expression instanceof PropertyExpression) && !isPrimitiveType(expressionType)) {
            List<ClassNode> tempTypes = getTemporaryTypesForExpression(expression);
            if (!tempTypes.isEmpty()) {
                ClassNode   superclass;
                ClassNode[] interfaces;
                if (expressionType instanceof WideningCategories.LowestUpperBoundClassNode) {
                    superclass = expressionType.getUnresolvedSuperClass(); // GROOVY-11815
                    interfaces = expressionType.getInterfaces();
                } else if (expressionType != null && expressionType.isInterface()) {
                    superclass = OBJECT_TYPE;
                    interfaces = new ClassNode[]{expressionType};
                } else {
                    superclass = expressionType;
                    interfaces = ClassNode.EMPTY_ARRAY;
                }

                List<ClassNode> types = new ArrayList<>();
                if (superclass != null && !superclass.equals(OBJECT_TYPE) // GROOVY-7333
                        && tempTypes.stream().noneMatch(t -> !t.equals(superclass) && t.isDerivedFrom(superclass))) { // GROOVY-9769
                    types.add(superclass);
                }
                for (ClassNode anInterface : interfaces) {
                    if (tempTypes.stream().noneMatch(t -> t.implementsInterface(anInterface))) { // GROOVY-9769
                        types.add(anInterface);
                    }
                }
                int tempTypesCount = tempTypes.size();
                if (tempTypesCount == 1 && types.isEmpty()) {
                    types.add(tempTypes.get(0));
                } else for (ClassNode tempType : tempTypes) {
                    if (!tempType.isInterface() // GROOVY-11290: keep most-specific types
                            ? (superclass == null || !superclass.isDerivedFrom(tempType))
                                    && (tempTypesCount == 1 || tempTypes.stream().noneMatch(t -> !t.equals(tempType) && t.isDerivedFrom(tempType)))
                            : (expressionType == null || !isOrImplements(expressionType, tempType))
                                    && (tempTypesCount == 1 || tempTypes.stream().noneMatch(t -> t != tempType && t.implementsInterface(tempType)))) {
                        types.add(tempType);
                    }
                }

                int typesCount = types.size();
                if (typesCount == 1) {
                    return types.get(0);
                } else if (typesCount > 1) {
                    return newIntersectionTypeClassNode(types);
                }
            }
        }
        return expressionType;
    }

    private static ClassNode newIntersectionTypeClassNode(final Collection<ClassNode> types) {
        int i = 0; // GROOVY-12000: distribute over a union so each alternative stands alone: T & (A | B) is (T & A) | (T & B)
        for (ClassNode type : types) {
            if (type instanceof UnionTypeClassNode union) {
                List<ClassNode> alternatives = new ArrayList<>();
                for (ClassNode delegate : union.getDelegates()) {
                    List<ClassNode> copy = new ArrayList<>(types);
                    copy.set(i, delegate);
                    ClassNode alternative = newIntersectionTypeClassNode(copy);
                    if (alternatives.stream().noneMatch(a -> implementsInterfaceOrIsSubclassOf(alternative, a))) {
                        alternatives.removeIf(a -> implementsInterfaceOrIsSubclassOf(a, alternative)); // subsumed
                        alternatives.add(alternative);
                    }
                }
                return newUnionTypeClassNode(alternatives);
            }
            i += 1;
        }
        Map<Boolean, List<ClassNode>> spec = types.stream().filter(t -> types.stream().noneMatch(o -> o != t // drop members implied by another member
                && implementsInterfaceOrIsSubclassOf(o, t) && !implementsInterfaceOrIsSubclassOf(t, o))).collect(Collectors.partitioningBy(ClassNode::isInterface));
        ClassNode[] interfaces = spec.get(Boolean.TRUE ).toArray(ClassNode[]::new);
        List<ClassNode> supers = spec.get(Boolean.FALSE);
        if (interfaces.length == 0) return supers.get(0);
        supers.add(OBJECT_TYPE); // ensure get(0) nothrow
        return new WideningCategories.LowestUpperBoundClassNode("IntersectionTypeClassNode", supers.get(0), interfaces);
    }

    private static ClassNode newUnionTypeClassNode(final Collection<ClassNode> types) {
        if (types.size() == 1) return types.iterator().next();
        var set = new LinkedHashSet<ClassNode>();
        for (ClassNode t : types) {
            if (t instanceof UnionTypeClassNode u) {
                Collections.addAll(set, u.getDelegates());
            } else {
                set.add(t);
            }
        }
        assert set.size() > 1;
        return new UnionTypeClassNode(set.toArray(ClassNode[]::new));
    }

    //--------------------------------------------------------------------------

    /**
     * Creates signature codecs for serialized type checking metadata.
     */
    public static class SignatureCodecFactory {
        /**
         * Returns the codec implementation for the requested signature version,
         * or {@code null} when this compiler does not implement {@code version}.
         *
         * @param version the {@code TypeCheckingInfo.version} member
         * @param classLoader loader used by version 1 to resolve class names
         * @return the codec, or {@code null} for an unknown, negative, or
         *         experimental version
         */
        public static SignatureCodec getCodec(final int version, final ClassLoader classLoader) {
            return switch (version) {
                case 1 -> new SignatureCodecVersion1(classLoader);
                default -> null;
            };
        }

        /**
         * Decodes an inferred return type, or returns {@code declared} when
         * {@code version} has no codec. {@code null} from {@link #getCodec}
         * means there is no inferred signature. The caller uses the method's
         * declared return type. This method does not read {@code signature}
         * in that case.
         *
         * @param version the {@code TypeCheckingInfo.version} member
         * @param signature the annotation's {@code inferredType} string
         * @param loader class loader passed to the codec
         * @param declared the method's declared return type
         * @return the decoded inferred type, or {@code declared}
         */
        static ClassNode inferredReturnOrDeclared(final int version, final String signature,
                final ClassLoader loader, final ClassNode declared) {
            SignatureCodec codec = getCodec(version, loader);
            if (codec == null) {
                return declared;
            }
            return codec.decode(signature);
        }
    }

    // class only used to store setter information when an expression of type
    // a.x = foo or x=foo is found and that it corresponds to a setter call
    private static class SetterInfo {
        final ClassNode receiverType;
        final String name;
        final List<MethodNode> setters;

        private SetterInfo(final ClassNode receiverType, final String name, final List<MethodNode> setters) {
            this.receiverType = receiverType;
            this.setters = setters;
            this.name = name;
        }
    }

    private class PropertyLookup extends ClassCodeVisitorSupport {
        private final ClassNode receiverType;
        private final Consumer<ClassNode> propertyType;

        PropertyLookup(final ClassNode receiverType, final Consumer<ClassNode> propertyType) {
            this.receiverType = receiverType;
            this.propertyType = propertyType;
        }

        @Override
        protected SourceUnit getSourceUnit() {
            return StaticTypeCheckingVisitor.this.getSourceUnit();
        }

        @Override
        public void visitField(final FieldNode node) {
            reportPropertyType(node.getType(), node.isStatic() ? null : node.getDeclaringClass());
        }

        @Override
        public void visitMethod(final MethodNode node) {
            if (isObjectGetClass(node)) { // "x.class" has the type of "x.getClass()"
                propertyType.accept(getClassType(receiverType));
            } else {
                reportPropertyType(node.getReturnType(), node.isStatic() ? null : node.getDeclaringClass());
            }
        }

        @Override
        public void visitProperty(final PropertyNode node) {
            reportPropertyType(node.getOriginType(), node.isStatic() ? null : node.getDeclaringClass());
        }

        private void reportPropertyType(ClassNode type, final ClassNode declaringClass) {
            if (declaringClass != null && !type.isGenericsPlaceHolder() && !type.isArray()
                    && isRawType(receiverType) && mentionsTypeParameterWithRawBound(type, receiverType)) {
                type = type.getPlainNodeReference(); // JLS 4.8: the erasure, not a raw bound
            } else if (declaringClass != null && GenericsUtils.hasUnresolvedGenerics(type)) { // GROOVY-10787
                Map<GenericsTypeName, GenericsType> spec = extractPlaceHolders(receiverType, declaringClass);
                type = applyGenericsContext(spec, type);
            }
            propertyType.accept(type);
        }
    }

    /**
     * Wrapper for a Parameter so it can be treated like a VariableExpression
     * and tracked in the {@code ifElseForWhileAssignmentTracker}.
     */
    private class ParameterVariableExpression extends VariableExpression {
        private final Parameter parameter;

        ParameterVariableExpression(final Parameter parameter) {
            super(parameter);
            this.parameter = parameter;

            ClassNode inferredType = getNodeMetaData(INFERRED_TYPE);
            if (inferredType == null) {
                inferredType = typeCheckingContext.controlStructureVariables.get(parameter); // for/catch/closure
                if (inferredType == null) {
                    inferredType = getTypeFromClosureArguments(parameter); // @ClosureParams or SAM-type coercion
                }
                setNodeMetaData(INFERRED_TYPE, inferredType != null ? inferredType : parameter.getType()); // GROOVY-10651
            }
        }

        @Override
        public Map<?, ?> getMetaDataMap() {
            return parameter.getMetaDataMap();
        }

        @Override
        public void setMetaDataMap(final Map<?, ?> metaDataMap) {
            parameter.setMetaDataMap(metaDataMap);
        }
    }

    /**
     * Memoizes inferred variable types so they can be restored after temporary rewrites.
     */
    protected class VariableExpressionTypeMemoizer extends ClassCodeVisitorSupport {
        private final boolean onlySharedVariables;
        private final Set<VariableExpression> decl = new HashSet<>();
        private final Map<VariableExpression, ClassNode> varOrigType;

        /**
         * Creates a memoizer that records all visible variable expressions.
         */
        public VariableExpressionTypeMemoizer(final Map<VariableExpression, ClassNode> varOrigType) {
            this(varOrigType, false);
        }

        /**
         * Creates a memoizer with optional filtering for shared variables only.
         */
        public VariableExpressionTypeMemoizer(final Map<VariableExpression, ClassNode> varOrigType, final boolean onlySharedVariables) {
            this.varOrigType = varOrigType;
            this.onlySharedVariables = onlySharedVariables;
        }

        /** {@inheritDoc} */
        @Override
        protected SourceUnit getSourceUnit() {
            return StaticTypeCheckingVisitor.this.getSourceUnit();
        }

        private boolean isOuterScopeShared(final Variable var) {
            return var.isClosureSharedVariable() && !decl.contains(var);
        }

        /** {@inheritDoc} */
        @Override
        public void visitVariableExpression(final VariableExpression expression) {
            Variable var = findTargetVariable(expression);
            if ((!onlySharedVariables || isOuterScopeShared(var)) && var instanceof VariableExpression ve) {
                ClassNode cn = ve.getNodeMetaData(INFERRED_TYPE);
                if (cn == null) cn = ve.getOriginType();
                varOrigType.put(ve, cn);
            }
            super.visitVariableExpression(expression);
        }

        /** {@inheritDoc} */
        @Override
        @SuppressWarnings("unchecked")
        public void visitDeclarationExpression(final DeclarationExpression expression) {
            if (expression.isMultipleAssignmentDeclaration()) {
                List<?> vars = expression.getTupleExpression().getExpressions();
                decl.addAll((List<VariableExpression>) vars);
            } else {
                decl.add(expression.getVariableExpression());
            }
            super.visitDeclarationExpression(expression);
        }
    }
}
