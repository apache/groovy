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
package org.apache.groovy.nativeimage;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What the bytecode of one class compiled by Groovy says about the members it
 * uses dynamically. A dynamic call site carries the method or property name as
 * a constant, so although the receiver type is unknown until run time, the
 * names are not. A name computed at run time ({@code obj."$name"()}) is not
 * visible here.
 */
final class DynamicUsage {

    private static final String INDY_INTERFACE = "org/codehaus/groovy/vmplugin/v8/IndyInterface";
    private static final String BYTECODE_ADAPTER = "org/codehaus/groovy/runtime/ScriptBytecodeAdapter";
    /** Prefix of the generated methods that hold the names of a class's classic call sites. */
    private static final String CALL_SITE_NAMES = "$createCallSiteArray";
    private static final String LAST_ARGUMENT_IS_NAME = "Ljava/lang/String;)";

    /** Names of methods called, and of methods taken as method pointers. */
    final Set<String> methodNames = new LinkedHashSet<>();
    /** Names of properties and fields read or written. */
    final Set<String> propertyNames = new LinkedHashSet<>();
    /** Binary names of classes used as constants: receivers of {@code new} and of static calls among them. */
    final Set<String> classConstants = new LinkedHashSet<>();
    /** Binary names of types values are cast or coerced to. */
    final Set<String> coercionTargets = new LinkedHashSet<>();

    /**
     * @param classFile the bytes of a class file
     * @return whether Groovy compiled the class
     */
    static boolean isCompiledByGroovy(byte[] classFile) {
        boolean[] result = new boolean[1];
        new ClassReader(classFile).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                for (String implemented : interfaces) {
                    // absent from native records, interfaces and annotations
                    if ("groovy/lang/GroovyObject".equals(implemented)) result[0] = true;
                }
                if ("groovy/lang/Script".equals(superName) || "groovy/lang/Closure".equals(superName)) result[0] = true;
            }

            @Override
            public void visitSource(String source, String debug) {
                if (source != null && source.endsWith(".groovy")) result[0] = true;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES);
        return result[0];
    }

    /**
     * @param classFile the bytes of a class file
     * @return the dynamic usage found in its methods
     */
    static DynamicUsage scan(byte[] classFile) {
        DynamicUsage usage = new DynamicUsage();
        new ClassReader(classFile).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                return usage.new Scanner(name.startsWith(CALL_SITE_NAMES));
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return usage;
    }

    private final class Scanner extends MethodVisitor {
        private final boolean namesCallSites;
        private final Set<String> strings = new LinkedHashSet<>();
        private String lastString;
        private Type lastClass;
        private boolean createsMap;

        Scanner(boolean namesCallSites) {
            super(Opcodes.ASM9);
            this.namesCallSites = namesCallSites;
        }

        @Override
        public void visitLdcInsn(Object value) {
            if (value instanceof String) {
                lastString = (String) value;
                strings.add(lastString);
            } else if (value instanceof Type && ((Type) value).getSort() == Type.OBJECT) {
                lastClass = (Type) value;
                classConstants.add(lastClass.getClassName());
            }
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap, Object... arguments) {
            if (!INDY_INTERFACE.equals(bootstrap.getOwner()) || arguments.length == 0 || !(arguments[0] instanceof String)) return;
            String member = (String) arguments[0];
            switch (name) {
                case "invoke":
                    methodNames.add(member);
                    if ("asType".equals(member)) coercedToLastClass();
                    break;
                case "getProperty":
                case "setProperty":
                    propertyNames.add(member);
                    break;
                case "cast":
                    coercedTo(Type.getReturnType(descriptor));
                    break;
                default: // "init": the class is a constant argument of the site
            }
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            if (!BYTECODE_ADAPTER.equals(owner)) return;
            if ("createMap".equals(name)) {
                createsMap = true;
            } else if ("asType".equals(name) || "castToType".equals(name)) {
                coercedToLastClass();
            } else if (lastString != null && descriptor.contains(LAST_ARGUMENT_IS_NAME)) {
                boolean method = name.startsWith("invoke") || name.startsWith("getMethodPointer");
                (method ? methodNames : propertyNames).add(lastString);
            }
        }

        @Override
        public void visitEnd() {
            // the keys of named arguments, which become property writes
            if (createsMap) {
                for (String string : strings) {
                    if (isIdentifier(string)) propertyNames.add(string);
                }
            }
            // classic call sites (indy=false) keep their names in an array, methods and properties alike
            if (namesCallSites) {
                methodNames.addAll(strings);
                propertyNames.addAll(strings);
            }
        }

        private void coercedToLastClass() {
            if (lastClass != null) coercedTo(lastClass);
        }

        private void coercedTo(Type type) {
            if (type.getSort() == Type.OBJECT) coercionTargets.add(type.getClassName());
        }
    }

    private static boolean isIdentifier(String string) {
        return !string.isEmpty() && Character.isJavaIdentifierStart(string.charAt(0))
                && string.chars().allMatch(Character::isJavaIdentifierPart);
    }
}
