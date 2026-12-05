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
package org.codehaus.groovy.transform;

import groovy.transform.NamedDelegate;
import groovy.transform.NamedParam;
import groovy.transform.NamedVariant;
import groovy.transform.stc.POJO;
import org.apache.groovy.ast.tools.AnnotatedNodeUtils;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.CodeVisitorSupport;
import org.codehaus.groovy.ast.ConstructorNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.PropertyNode;
import org.codehaus.groovy.ast.expr.ArgumentListExpression;
import org.codehaus.groovy.ast.expr.ClosureExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.ExpressionTransformer;
import org.codehaus.groovy.ast.expr.MethodCallExpression;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.ForStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.ast.tools.GenericsUtils;
import org.codehaus.groovy.control.CompilePhase;
import org.codehaus.groovy.control.SourceUnit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static java.util.stream.Collectors.joining;
import static org.apache.groovy.ast.tools.ClassNodeUtils.addGeneratedConstructor;
import static org.apache.groovy.ast.tools.ClassNodeUtils.addGeneratedMethod;
import static org.apache.groovy.ast.tools.ClassNodeUtils.formatTypeName;
import static org.apache.groovy.ast.tools.ClassNodeUtils.isInnerClass;
import static org.apache.groovy.ast.tools.VisibilityUtils.getVisibility;
import static org.codehaus.groovy.ast.ClassHelper.MAP_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.OBJECT_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.STRING_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveType;
import static org.codehaus.groovy.ast.ClassHelper.make;
import static org.codehaus.groovy.ast.tools.GeneralUtils.args;
import static org.codehaus.groovy.ast.tools.GeneralUtils.asX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.block;
import static org.codehaus.groovy.ast.tools.GeneralUtils.callThisX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.callX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.castX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.classX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.constX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ctorX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.declS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.defaultValueX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.getAllProperties;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ifS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.isNullX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.list2args;
import static org.codehaus.groovy.ast.tools.GeneralUtils.localVarX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.notX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.param;
import static org.codehaus.groovy.ast.tools.GeneralUtils.plusX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.propX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.stmt;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ternaryX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.throwS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.varX;
import static org.objectweb.asm.Opcodes.ACC_PRIVATE;

/**
 * Handles generation of variant methods with named parameters via the {@link NamedVariant} annotation.
 */
@GroovyASTTransformation(phase = CompilePhase.SEMANTIC_ANALYSIS)
public class NamedVariantASTTransformation extends AbstractASTTransformation {

    private static final ClassNode NAMED_PARAM_TYPE = make(NamedParam.class);
    private static final ClassNode NAMED_VARIANT_TYPE = make(NamedVariant.class);
    private static final ClassNode NAMED_DELEGATE_TYPE = make(NamedDelegate.class);
    private static final ClassNode ILLEGAL_ARGUMENT_TYPE = make(IllegalArgumentException.class);
    private static final ClassNode ASSERTION_ERROR_TYPE = make(AssertionError.class);
    private static final ClassNode POJO_TYPE = make(POJO.class);

    private static final String NAMED_VARIANT = "@" + NAMED_VARIANT_TYPE.getNameWithoutPackage();

    @Override
    public void visit(final ASTNode[] nodes, final SourceUnit source) {
        init(nodes, source);
        MethodNode mNode = (MethodNode) nodes[1];
        AnnotationNode anno = (AnnotationNode) nodes[0];
        if (!NAMED_VARIANT_TYPE.equals(anno.getClassNode())) return;

        Parameter[] mNodeParams = mNode.getParameters();
        if (mNodeParams.length == 0) {
            addError("Error during " + NAMED_VARIANT + " processing. No-arg methods aren't supported.", mNode);
            return;
        }

        // GEP-21 Shape C: discard any stubber-emitted placeholder Map-variant
        // for this method/constructor so the createMapVariant duplicate-method
        // check sees only genuine user-declared overloads.
        ClassNode declaringClass = mNode.getDeclaringClass();
        if (declaringClass != null) {
            if (mNode instanceof ConstructorNode) {
                declaringClass.getDeclaredConstructors().removeIf(StubberSupport::isStub);
            } else {
                List<MethodNode> stubs = new ArrayList<>();
                for (MethodNode m : declaringClass.getMethods()) {
                    if (StubberSupport.isStub(m)) stubs.add(m);
                }
                stubs.forEach(declaringClass::removeMethod);
            }
        }

        // a default value is evaluated by a generated member, where a parameter captured by a closure doesn't exist
        for (Parameter mNodeParam : mNodeParams) {
            if (mNodeParam.hasInitialExpression()) {
                Parameter captured = findClosureCapturedParameter(mNodeParam.getInitialExpression(), mNodeParams);
                if (captured != null) {
                    addError("Error during " + NAMED_VARIANT + " processing. The default value of parameter '" + mNodeParam.getName() +
                            "' can't reference parameter '" + captured.getName() + "' from within a closure.", mNodeParam);
                    return;
                }
            }
        }

        boolean autoDelegate = memberHasValue(anno, "autoDelegate", Boolean.TRUE);
        boolean coerce = memberHasValue(anno, "coerce", Boolean.TRUE);
        Parameter mapParam = param(GenericsUtils.nonGeneric(MAP_TYPE), "namedArgs");
        List<Parameter> genParams = new ArrayList<>();
        genParams.add(mapParam);
        ClassNode cNode = mNode.getDeclaringClass();
        BlockStatement inner = new BlockStatement();
        ArgumentListExpression args = new ArgumentListExpression();
        List<String> propNames = new ArrayList<>();

        // first pass, just check for annotations of interest
        boolean annoFound = false;
        for (Parameter mNodeParam : mNodeParams) {
            if (AnnotatedNodeUtils.hasAnnotation(mNodeParam, NAMED_PARAM_TYPE) || AnnotatedNodeUtils.hasAnnotation(mNodeParam, NAMED_DELEGATE_TYPE)) {
                annoFound = true;
                break;
            }
        }

        List<Parameter> sharedParams = new ArrayList<>();
        List<Expression> sharedArgs = new ArrayList<>();
        if (!annoFound && autoDelegate) { // the first param is the delegate
            Expression delegate = processDelegateParam(mNode, mapParam, propNames, mNodeParams[0]);
            if (delegate != null) args.addExpression(delegate);
        } else {
            Map<Parameter, Expression> seen = new HashMap<>();
            for (Parameter mNodeParam : mNodeParams) {
                if (!annoFound) {
                    if (!processImplicitNamedParam(this, mNode, mapParam, inner, args, propNames, mNodeParam, coerce, seen)) return;
                } else if (AnnotatedNodeUtils.hasAnnotation(mNodeParam, NAMED_PARAM_TYPE)) {
                    if (!processExplicitNamedParam(mNode, mapParam, inner, args, propNames, mNodeParam, coerce, seen)) return;
                } else if (AnnotatedNodeUtils.hasAnnotation(mNodeParam, NAMED_DELEGATE_TYPE)) {
                    Expression delegate = processDelegateParam(mNode, mapParam, propNames, mNodeParam);
                    if (delegate == null) return;
                    if (isReferencedByDefault(mNodeParam, mNodeParams)) {
                        // evaluate once and share the instance with the default value(s) that reference it
                        if (mNode instanceof ConstructorNode) { // no statements allowed before this(...): pass to a helper constructor
                            Parameter shared = param(mNodeParam.getType(), mNodeParam.getName());
                            sharedParams.add(shared);
                            sharedArgs.add(delegate);
                            delegate = varX(shared);
                        } else {
                            VariableExpression local = localVarX(mNodeParam.getName(), mNodeParam.getType());
                            inner.addStatement(declS(local, delegate));
                            delegate = varX(local);
                        }
                        seen.put(mNodeParam, delegate);
                    }
                    args.addExpression(delegate);
                } else {
                    if (mNodeParam.hasInitialExpression()) {
                        // evaluated by a default-argument variant, where the shared delegate instance isn't available
                        for (Parameter p : mNodeParams) {
                            if (AnnotatedNodeUtils.hasAnnotation(p, NAMED_DELEGATE_TYPE) && references(mNodeParam.getInitialExpression(), p)) {
                                addError("Error during " + NAMED_VARIANT + " processing. The default value of positional parameter '" + mNodeParam.getName() +
                                        "' can't reference @" + NAMED_DELEGATE_TYPE.getNameWithoutPackage() + " parameter '" + p.getName() + "'.", mNodeParam);
                                return;
                            }
                        }
                    }
                    Parameter genParam = mNodeParam;
                    if (mNodeParam.hasInitialExpression()) {
                        // own copy: default-argument expansion of the original method clears the shared parameter's default
                        genParam = new Parameter(mNodeParam.getType(), mNodeParam.getName(), getDefaultValue(mNodeParam.getInitialExpression(), seen));
                        seen.put(mNodeParam, varX(genParam));
                    }
                    args.addExpression(asType(varX(genParam), genParam.getType(), coerce));
                    if (hasDuplicates(this, mNode, propNames, mNodeParam.getName())) return;
                    genParams.add(genParam);
                }
            }
        }
        createMapVariant(this, mNode, anno, mapParam, genParams, cNode, inner, args, propNames, sharedParams, sharedArgs);
    }

    private static boolean isReferencedByDefault(final Parameter param, final Parameter[] params) {
        for (Parameter p : params) {
            if (p.hasInitialExpression() && references(p.getInitialExpression(), param)) return true;
        }
        return false;
    }

    private static Parameter findClosureCapturedParameter(final Expression expression, final Parameter[] params) {
        Parameter[] found = {null};
        expression.visit(new CodeVisitorSupport() {
            private int closureDepth;

            @Override
            public void visitClosureExpression(final ClosureExpression e) {
                closureDepth += 1;
                super.visitClosureExpression(e);
                closureDepth -= 1;
            }

            @Override
            public void visitVariableExpression(final VariableExpression e) {
                if (closureDepth > 0 && found[0] == null) {
                    for (Parameter p : params) {
                        if (e.getAccessedVariable() == p) found[0] = p;
                    }
                }
            }
        });
        return found[0];
    }

    private static boolean references(final Expression expression, final Parameter param) {
        boolean[] found = {false};
        expression.visit(new CodeVisitorSupport() {
            @Override
            public void visitVariableExpression(final VariableExpression e) {
                if (e.getAccessedVariable() == param) found[0] = true;
            }
        });
        return found[0];
    }

    // for backwards compatibility
    static boolean processImplicitNamedParam(final ErrorCollecting xform, final MethodNode mNode, final Parameter mapParam, final BlockStatement inner, final ArgumentListExpression args, final List<String> propNames, final Parameter fromParam, final boolean coerce) {
        return processImplicitNamedParam(xform, mNode, mapParam, inner, args, propNames, fromParam, coerce, null);
    }

    static boolean processImplicitNamedParam(final ErrorCollecting xform, final MethodNode mNode, final Parameter mapParam, final BlockStatement inner, final ArgumentListExpression args, final List<String> propNames, final Parameter fromParam, final boolean coerce, Map<Parameter, Expression> seen) {
        String name = fromParam.getName();
        ClassNode type = fromParam.getType();
        boolean required = !fromParam.hasInitialExpression();
        if (hasDuplicates(xform, mNode, propNames, name)) return false;

        mapParam.addAnnotation(createNamedParam(name, type, required));

        if (required) {
            inner.addStatement(requiredCheckS(mNode, mapParam, name));
        }
        Expression defValue = getDefaultValue(fromParam.getInitialExpression(), seen);
        Expression initExpr = namedParamValue(mapParam, name, type, coerce, defValue);
        if (seen != null) {
            seen.put(fromParam, initExpr);
        }
        args.addExpression(initExpr);
        return true;
    }

    /**
     * Creates a NamedParam annotation node with the given configuration.
     *
     * @param name the parameter name
     * @param type the parameter class type
     * @param required whether the parameter is required
     * @return a new AnnotationNode for @NamedParam
     */
    public static AnnotationNode createNamedParam(String name, ClassNode type, boolean required) {
        AnnotationNode namedParam = new AnnotationNode(NAMED_PARAM_TYPE);
        namedParam.addMember("value", constX(name));
        namedParam.addMember("type", classX(type));
        namedParam.addMember("required", constX(required, true));
        return namedParam;
    }

    private boolean processExplicitNamedParam(final MethodNode mNode, final Parameter mapParam, final BlockStatement inner, final ArgumentListExpression args, final List<String> propNames, final Parameter fromParam, final boolean coerce, Map<Parameter, Expression> seen) {
        AnnotationNode namedParam = fromParam.getAnnotations(NAMED_PARAM_TYPE).get(0);

        String name = getMemberStringValue(namedParam, "value");
        if (name == null) {
            name = fromParam.getName();
            namedParam.addMember("value", constX(name));
        }
        if (hasDuplicates(this, mNode, propNames, name)) return false;

        ClassNode type = getMemberClassValue(namedParam, "type");
        if (type == null) {
            type = fromParam.getType();
            namedParam.addMember("type", classX(type));
        } else {
            // TODO: Check attribute type is assignable to declared param type?
        }

        boolean required = memberHasValue(namedParam, "required", Boolean.TRUE);
        if (required) {
            if (fromParam.hasInitialExpression()) {
                addError("Error during " + NAMED_VARIANT + " processing. A required parameter can't have an initial value.", fromParam);
                return false;
            }
            inner.addStatement(requiredCheckS(mNode, mapParam, name));
        }
        Expression defValue = getDefaultValue(fromParam.getInitialExpression(), seen);
        Expression initExpr = namedParamValue(mapParam, name, type, coerce, defValue);
        seen.put(fromParam, initExpr);
        args.addExpression(initExpr);
        mapParam.addAnnotation(namedParam);
        fromParam.getAnnotations().remove(namedParam);
        return true;
    }

    private Expression processDelegateParam(final MethodNode mNode, final Parameter mapParam, final List<String> propNames, final Parameter fromParam) {
        if (isInnerClass(fromParam.getType()) && mNode.isStatic()) {
            addError("Error during " + NAMED_VARIANT + " processing. Delegate type '" + fromParam.getType().getNameWithoutPackage() + "' is an inner class which is not supported.", mNode);
            return null;
        }

        Set<String> names = new HashSet<>();
        List<PropertyNode> props = getAllProperties(names, fromParam.getType(), true, false, false, true, false, true);
        for (String name : names) {
            if (hasDuplicates(this, mNode, propNames, name)) return null;
        }
        for (PropertyNode prop : props) {
            // create annotation @NamedParam(value='name', type=PropertyType)
            AnnotationNode namedParam = new AnnotationNode(NAMED_PARAM_TYPE);
            namedParam.addMember("value", constX(prop.getName()));
            namedParam.addMember("type", classX(prop.getType()));
            mapParam.addAnnotation(namedParam);
        }

        Expression[] subMapArgs = names.stream().map(name -> constX(name)).toArray(Expression[]::new);
        MethodCallExpression delegateMap = callX(varX(mapParam), "subMap", args(subMapArgs));
        delegateMap.setImplicitThis(false); // required for use before this/super ctor call
        return castX(fromParam.getType(), delegateMap);
    }

    private static boolean hasDuplicates(final ErrorCollecting xform, final MethodNode mNode, final List<String> propNames, final String next) {
        if (propNames.contains(next)) {
            xform.addError("Error during " + NAMED_VARIANT + " processing. Duplicate property '" + next + "' found.", mNode);
            return true;
        }
        propNames.add(next);
        return false;
    }

    static void createMapVariant(final ErrorCollecting xform, final MethodNode mNode, final AnnotationNode anno, final Parameter mapParam, final List<Parameter> genParams, final ClassNode cNode, final BlockStatement inner, final ArgumentListExpression args, final List<String> propNames) {
        createMapVariant(xform, mNode, anno, mapParam, genParams, cNode, inner, args, propNames, List.of(), List.of());
    }

    private static void createMapVariant(final ErrorCollecting xform, final MethodNode mNode, final AnnotationNode anno, final Parameter mapParam, final List<Parameter> genParams, final ClassNode cNode, final BlockStatement inner, final ArgumentListExpression args, final List<String> propNames, final List<Parameter> sharedParams, final List<Expression> sharedArgs) {
        boolean isCtor = mNode instanceof ConstructorNode;
        String kind = isCtor ? "constructor" : "method";
        if (!(mNode instanceof ConstructorNode)) {
            inner.getStatements().add(0, ifS(isNullX(varX(mapParam)),
                    throwS(ctorX(ILLEGAL_ARGUMENT_TYPE, args(constX("Named parameter map cannot be null"))))));
        }
        // a key is checked by its String form: in POJO mode by String.valueOf, otherwise by a Groovy cast, which formats keys such as arrays differently
        String conditionText = callX(list2args(propNames), "contains", varX("namedArgKey")).getText();
        boolean pojo = isPojo(cNode);
        Parameter namedArgKey = param(pojo ? OBJECT_TYPE : STRING_TYPE, "namedArgKey");
        Expression keyText = pojo ? stringValueOfX(varX(namedArgKey)) : varX(namedArgKey);
        inner.addStatement(
                new ForStatement(
                        namedArgKey,
                        callX(varX(mapParam), "keySet"),
                        assertS(callX(list2args(propNames), "contains", keyText), conditionText,
                                concatX(constX("Unrecognized namedArgKey: "), stringValueOfX(varX(namedArgKey))))
                ));

        Parameter[] genParamsArray = genParams.toArray(Parameter.EMPTY_ARRAY);
        if (cNode.hasMethod(mNode.getName(), genParamsArray)) {
            xform.addError("Error during " + NAMED_VARIANT + " processing. Class " + cNode.getNameWithoutPackage() +
                    " already has a named-arg " + (mNode instanceof ConstructorNode ? "constructor" : "method") +
                    " of type " + genParams, mNode);
            return;
        }
        // the Verifier creates a variant of the named-arg method for each default argument: these must not clash either
        for (ClassNode[] types : (Iterable<ClassNode[]>) TupleConstructorASTTransformation.variants(genParamsArray).skip(1)::iterator) {
            Parameter[] variant = Arrays.stream(types).map(t -> param(t, "arg")).toArray(Parameter[]::new);
            if (isCtor ? cNode.getDeclaredConstructor(variant) != null : cNode.getDeclaredMethod(mNode.getName(), variant) != null) {
                xform.addError("Error during " + NAMED_VARIANT + " processing. Class " + cNode.getNameWithoutPackage() +
                        " already has " + kind + " " + signature(isCtor ? cNode.getNameWithoutPackage() : mNode.getName(), variant) +
                        " which duplicates a default-argument variant of the named-arg " + kind, mNode);
                return;
            }
        }

        BlockStatement body = new BlockStatement();
        int modifiers = getVisibility(anno, mNode, mNode.getClass(), mNode.getModifiers());
        if (isCtor && !sharedParams.isEmpty()) {
            // Map ctor -> private helper ctor that receives the shared delegate(s) as parameters
            Map<Parameter, Expression> renames = new HashMap<>();
            List<Parameter> helperParams = new ArrayList<>();
            helperParams.add(mapParam);
            ArgumentListExpression helperCallArgs = new ArgumentListExpression(varX(mapParam));
            for (Parameter p : genParams.subList(1, genParams.size())) {
                Parameter copy = param(p.getType(), p.getName()); // no default: helper gets no variants
                renames.put(p, varX(copy));
                helperParams.add(copy);
                helperCallArgs.addExpression(varX(p));
            }
            helperParams.addAll(sharedParams);
            sharedArgs.forEach(helperCallArgs::addExpression);
            Parameter[] helperParamsArray = helperParams.toArray(Parameter.EMPTY_ARRAY);
            if (cNode.getDeclaredConstructor(helperParamsArray) != null) {
                xform.addError("Error during " + NAMED_VARIANT + " processing. Class " + cNode.getNameWithoutPackage() +
                        " already has constructor " + signature(cNode.getNameWithoutPackage(), helperParamsArray) +
                        " which is needed because a default value references a @" + NAMED_DELEGATE_TYPE.getNameWithoutPackage() + " parameter", mNode);
                return;
            }
            ArgumentListExpression targetArgs = new ArgumentListExpression();
            args.getExpressions().forEach(e -> targetArgs.addExpression(replaceVariables(e, renames)));
            BlockStatement helperBody = block(stmt(ctorX(ClassNode.THIS, targetArgs)), inner);
            addGeneratedConstructor(cNode, ACC_PRIVATE, helperParamsArray, mNode.getExceptions(), helperBody);

            body.addStatement(stmt(ctorX(ClassNode.THIS, helperCallArgs)));
            addGeneratedConstructor(cNode, modifiers, genParamsArray, mNode.getExceptions(), body);
        } else if (isCtor) {
            body.addStatement(stmt(ctorX(ClassNode.THIS, args)));
            body.addStatement(inner);
            addGeneratedConstructor(cNode,
                    modifiers,
                    genParamsArray,
                    mNode.getExceptions(),
                    body
            );
        } else {
            inner.addStatement(stmt(callThisX(mNode.getName(), args))); // in scope of any shared delegate local
            body.addStatement(inner);
            addGeneratedMethod(cNode,
                    mNode.getName(),
                    modifiers,
                    mNode.getReturnType(),
                    genParamsArray,
                    mNode.getExceptions(),
                    body
            );
        }
    }

    private static boolean isPojo(final ClassNode cNode) {
        return !cNode.getAnnotations(POJO_TYPE).isEmpty();
    }

    private static Statement requiredCheckS(final MethodNode mNode, final Parameter mapParam, final String name) {
        Expression condition = containsKey(mapParam, name);
        Expression prefix = constX("Missing required named argument '" + name + "'. Keys found: ");
        Expression keys = callX(varX(mapParam), "keySet");
        // outside POJO mode the keys are formatted the Groovy way, which differs from toString() for keys such as arrays
        Expression message = isPojo(mNode.getDeclaringClass()) ? concatX(prefix, stringValueOfX(keys)) : plusX(prefix, keys);
        return assertS(condition, condition.getText(), message);
    }

    /**
     * Creates a check that throws the {@link AssertionError} an {@code assert} statement with the given
     * condition and message would throw, without calling into the Groovy runtime for it.
     */
    private static Statement assertS(final Expression condition, final String conditionText, final Expression message) {
        Expression text = concatX(message, constX(". Expression: " + conditionText));
        return ifS(notX(condition), throwS(ctorX(ASSERTION_ERROR_TYPE, args(castX(OBJECT_TYPE, text)))));
    }

    private static Expression concatX(final Expression string, final Expression other) {
        return callX(string, "concat", other);
    }

    private static Expression stringValueOfX(final Expression value) {
        return callX(STRING_TYPE, "valueOf", castX(OBJECT_TYPE, value));
    }

    private static String signature(final String name, final Parameter[] params) {
        return name + "(" + Arrays.stream(params).map(p -> formatTypeName(p.getType())).collect(joining(",")) + ")";
    }

    private static Expression getDefaultValue(final Expression defaultValue, final Map<Parameter, Expression> seen) {
        if (defaultValue != null && seen != null && !seen.isEmpty()) { // GROOVY-10561, GROOVY-10889, GROOVY-11325
            return replaceVariables(defaultValue, seen);
        }
        return defaultValue;
    }

    // replaces references to the given parameters, at any depth
    private static Expression replaceVariables(final Expression expression, final Map<Parameter, Expression> replacements) {
        ExpressionTransformer transformer = new ExpressionTransformer() {
            @Override
            public Expression transform(final Expression e) {
                if (e instanceof VariableExpression v) { // maybe it's a reference to a previous parameter
                    Expression replacement = replacements.get(v.getAccessedVariable());
                    return replacement != null ? replacement : e;
                }
                return e.transformExpression(this);
            }
        };
        return transformer.transform(expression);
    }

    private static Expression namedParamValue(final Parameter mapParam, final String name, final ClassNode type, final boolean coerce, Expression defaultValue) {
        Expression value = propX(varX(mapParam), name); // TODO: "map.get(name)"
        if (defaultValue == null && isPrimitiveType(type)) {
            defaultValue = defaultValueX(type);
        }
        if (defaultValue != null) {
            value = ternaryX(containsKey(mapParam, name), value, defaultValue);
        }
        return asType(value, type, coerce);
    }

    private static Expression containsKey(final Parameter mapParam, final String name) {
        MethodCallExpression call = callX(varX(mapParam), "containsKey", constX(name));
        call.setImplicitThis(false); // required for use before super ctor call
        call.setMethodTarget(MAP_TYPE.getMethods("containsKey").get(0));
        return call;
    }

    private static Expression asType(final Expression value, final ClassNode type, final boolean coerce) {
        return coerce ? asX(type, value) : /*castX(*/value/*)*/;
    }
}
