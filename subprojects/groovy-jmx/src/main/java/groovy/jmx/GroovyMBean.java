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
package groovy.jmx;

import groovy.lang.GroovyObjectSupport;
import groovy.lang.GroovyRuntimeException;
import groovy.lang.MissingMethodException;

import javax.management.Attribute;
import javax.management.JMException;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanException;
import javax.management.MBeanInfo;
import javax.management.MBeanOperationInfo;
import javax.management.MBeanParameterInfo;
import javax.management.MBeanServerConnection;
import javax.management.ObjectName;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A GroovyObject facade for an underlying MBean which acts like a normal
 * groovy object but which is actually implemented via
 * an underlying JMX MBean.
 * Properties and normal method invocations
 * delegate to the MBeanServer to the actual MBean.
 */
public class GroovyMBean extends GroovyObjectSupport {
    private final MBeanServerConnection server;
    private final ObjectName name;
    private final MBeanInfo beanInfo;
    private final boolean ignoreErrors;
    private final Map<String, List<MBeanOperationResolver.Operation>> operations = new HashMap<>();

    /**
     * Creates a facade for the named MBean.
     *
     * @param server the server connection to use
     * @param objectName the name of the target MBean
     * @throws JMException if the MBean name is invalid or metadata cannot be read
     * @throws IOException if the server connection fails
     */
    public GroovyMBean(MBeanServerConnection server, String objectName) throws JMException, IOException {
        this(server, objectName, false);
    }

    /**
     * Creates a facade for the named MBean.
     *
     * @param server the server connection to use
     * @param objectName the name of the target MBean
     * @param ignoreErrors whether access errors should be ignored
     * @throws JMException if the MBean name is invalid or metadata cannot be read
     * @throws IOException if the server connection fails
     */
    public GroovyMBean(MBeanServerConnection server, String objectName, boolean ignoreErrors) throws JMException, IOException {
        this(server, new ObjectName(objectName), ignoreErrors);
    }

    /**
     * Creates a facade for the named MBean.
     *
     * @param server the server connection to use
     * @param name the object name of the target MBean
     * @throws JMException if metadata cannot be read
     * @throws IOException if the server connection fails
     */
    public GroovyMBean(MBeanServerConnection server, ObjectName name) throws JMException, IOException {
        this(server, name, false);
    }

    /**
     * Creates a facade for the named MBean.
     *
     * @param server the server connection to use
     * @param name the object name of the target MBean
     * @param ignoreErrors whether access errors should be ignored
     * @throws JMException if metadata cannot be read
     * @throws IOException if the server connection fails
     */
    public GroovyMBean(MBeanServerConnection server, ObjectName name, boolean ignoreErrors) throws JMException, IOException {
        this.server = server;
        this.name = name;
        this.ignoreErrors = ignoreErrors;
        this.beanInfo = server.getMBeanInfo(name);

        MBeanOperationInfo[] operationInfos = beanInfo.getOperations();
        for (MBeanOperationInfo info : operationInfos) {
            String[] signature = createSignature(info);
            String operationKey = createOperationKey(info.getName(), signature.length);
            List<MBeanOperationResolver.Operation> group = operations.computeIfAbsent(operationKey, key -> new ArrayList<>(1));
            // an operation listed twice with the same signature is one operation
            group.removeIf(operation -> operation.matches(info.getName(), signature));
            group.add(new MBeanOperationResolver.Operation(info.getName(), signature));
        }
    }

    /**
     * Returns the backing server connection.
     *
     * @return the server connection
     */
    public MBeanServerConnection server() {
        return server;
    }

    /**
     * Returns the object name of the wrapped MBean.
     *
     * @return the MBean name
     */
    public ObjectName name() {
        return name;
    }

    /**
     * Returns cached metadata for the wrapped MBean.
     *
     * @return the MBean metadata
     */
    public MBeanInfo info() {
        return beanInfo;
    }

    /**
     * Reads an attribute from the wrapped MBean.
     *
     * @param property the attribute name
     * @return the attribute value
     */
    @Override
    public Object getProperty(String property) {
        try {
            return server.getAttribute(name, property);
        }
        catch (MBeanException e) {
            throwExceptionWithTarget("Could not access property: " + property + ". Reason: ", e);
        }
        catch (Exception e) {
            if (!ignoreErrors)
            throwException("Could not access property: " + property + ". Reason: ", e);
        }
        return null;
    }

    /**
     * Writes an attribute on the wrapped MBean.
     *
     * @param property the attribute name
     * @param value the new attribute value
     */
    @Override
    public void setProperty(String property, Object value) {
        try {
            server.setAttribute(name, new Attribute(property, value));
        }
        catch (MBeanException e) {
            throwExceptionWithTarget("Could not set property: " + property + ". Reason: ", e);
        }
        catch (Exception e) {
            throwException("Could not set property: " + property + ". Reason: ", e);
        }
    }

    /**
     * Invokes an operation on the wrapped MBean.
     * <p>
     * When multiple operations share the same name and parameter count, the
     * overload is selected using Groovy's dynamic method selection and argument
     * coercion rules:
     * <ul>
     * <li>For a {@code null} argument, dynamic Groovy distance rules apply
     *     (for example, {@link Object} is preferred over {@link String}, while
     *     among equal-distance interfaces or reference array types the strictly
     *     more specific signature wins).</li>
     * <li>Because Groovy boxes primitive arguments before invoking this method,
     *     exact wrapper parameters are preferred over primitive parameters when
     *     both overloads exist.</li>
     * <li>Among candidates with equal distance, a strictly more specific
     *     signature wins; if none does, the call is ambiguous and a
     *     {@link GroovyRuntimeException} is thrown.</li>
     * <li>If no operation is applicable, a {@link MissingMethodException}
     *     is thrown, unless the parameter types of some operations cannot be loaded
     *     on the client: the last such operation in
     *     {@link MBeanInfo#getOperations()} order is then invoked, and the server
     *     decides whether the arguments match it.</li>
     * </ul>
     * A single matching operation is dispatched directly without client-side
     * type resolution or coercion. To invoke an exact signature explicitly, call
     * {@link MBeanServerConnection#invoke(ObjectName, String, Object[], String[])}
     * via {@link #server()} and {@link #name()}.
     *
     * @param method the operation name
     * @param arguments the operation arguments
     * @return the invocation result
     */
    @Override
    public Object invokeMethod(String method, Object arguments) {
        Object[] argArray;
        if (arguments instanceof Object[] array) {
            argArray = array;
        } else {
            argArray = new Object[]{arguments};
        }
        List<MBeanOperationResolver.Operation> matches =
                MBeanOperationResolver.filter(operations.get(createOperationKey(method, argArray.length)), method, argArray.length);
        if (matches.isEmpty()) {
            return super.invokeMethod(method, arguments);
        }

        MBeanOperationResolver.Selection selection = matches.size() == 1
                ? new MBeanOperationResolver.Selection(matches.get(0), null)
                : MBeanOperationResolver.select(matches, argArray, name);
        try {
            Object[] callArgs = MBeanOperationResolver.prepareArguments(argArray, selection.types);
            return server.invoke(name, method, callArgs, selection.operation.signature);
        }
        catch (MBeanException e) {
            throwExceptionWithTarget("Could not invoke method: " + method + ". Reason: ", e);
        }
        catch (Exception e) {
            throwException("Could not invoke method: " + method + ". Reason: ", e);
        }
        return null;
    }

    /**
     * Builds the signature array for an operation.
     *
     * @param info the operation metadata
     * @return the operation signature
     */
    protected String[] createSignature(MBeanOperationInfo info) {
        MBeanParameterInfo[] params = info.getSignature();
        String[] answer = new String[params.length];
        for (int i = 0; i < params.length; i++) {
            answer[i] = params[i].getType();
        }
        return answer;
    }

    /**
     * Groups operations that share a name and a parameter count.
     * Overloads in that group are distinguished when the operation is invoked.
     *
     * @param operation the mbean operation name
     * @param params the number of parameters the operation supports
     * @return key for the overload group
     */
    protected String createOperationKey(String operation, int params) {
        return operation + "_" + params;
    }

    /**
     * List of the names of each of the attributes on the MBean
     *
     * @return list of attribute names
     */
    public Collection<String> listAttributeNames() {
        List<String> list = new ArrayList<String>();
        try {
            MBeanAttributeInfo[] attrs = beanInfo.getAttributes();
            for (MBeanAttributeInfo attr : attrs) {
                list.add(attr.getName());
            }
        } catch (Exception e) {
            throwException("Could not list attribute names. Reason: ", e);
        }
        return list;
    }

    /**
     * The values of each of the attributes on the MBean
     *
     * @return list of values of each attribute
     */
    public List<String> listAttributeValues() {
        List<String> list = new ArrayList<String>();
        Collection<String> names = listAttributeNames();
        for (String name : names) {
            try {
                Object val = this.getProperty(name);
                if (val != null) {
                    list.add(name + " : " + val.toString());
                }
            } catch (Exception e) {
                throwException("Could not list attribute values. Reason: ", e);
            }
        }
        return list;
    }

    /**
     * List of string representations of all the attributes on the MBean.
     *
     * @return list of descriptions of each attribute on the mbean
     */
    public Collection<String> listAttributeDescriptions() {
        List<String> list = new ArrayList<String>();
        try {
            MBeanAttributeInfo[] attrs = beanInfo.getAttributes();
            for (MBeanAttributeInfo attr : attrs) {
                list.add(describeAttribute(attr));
            }
        } catch (Exception e) {
            throwException("Could not list attribute descriptions. Reason: ", e);
        }
        return list;
    }

    /**
     * Description of the specified attribute name.
     *
     * @param attr - the attribute
     * @return String the description
     */
    protected String describeAttribute(MBeanAttributeInfo attr) {
        StringBuilder buf = new StringBuilder();
        buf.append("(");
        if (attr.isReadable()) {
            buf.append("r");
        }
        if (attr.isWritable()) {
            buf.append("w");
        }
        buf.append(") ")
                .append(attr.getType())
                .append(" ")
                .append(attr.getName());
        return buf.toString();
    }

    /**
     * Description of the specified attribute name.
     *
     * @param attributeName - stringified name of the attribute
     * @return the description
     */
    public String describeAttribute(String attributeName) {
        String ret = "Attribute not found";
        try {
            MBeanAttributeInfo[] attributes = beanInfo.getAttributes();
            for (MBeanAttributeInfo attribute : attributes) {
                if (attribute.getName().equals(attributeName)) {
                    return describeAttribute(attribute);
                }
            }
        } catch (Exception e) {
            throwException("Could not describe attribute '" + attributeName + "'. Reason: ", e);
        }
        return ret;
    }

    /**
     * Names of all the operations available on the MBean.
     *
     * @return all the operations on the MBean
     */
    public Collection<String> listOperationNames() {
        List<String> list = new ArrayList<String>();
        try {
            MBeanOperationInfo[] operations = beanInfo.getOperations();
            for (MBeanOperationInfo operation : operations) {
                list.add(operation.getName());
            }
        } catch (Exception e) {
            throwException("Could not list operation names. Reason: ", e);
        }
        return list;
    }

    /**
     * Description of all the operations available on the MBean.
     *
     * @return full description of each operation on the MBean
     */
    public Collection<String> listOperationDescriptions() {
        List<String> list = new ArrayList<String>();
        try {
            MBeanOperationInfo[] operations = beanInfo.getOperations();
            for (MBeanOperationInfo operation : operations) {
                list.add(describeOperation(operation));
            }
        } catch (Exception e) {
            throwException("Could not list operation descriptions. Reason: ", e);
        }
        return list;
    }

    /**
     * Get the description of the specified operation.  This returns a Collection since
     * operations can be overloaded and one operationName can have multiple forms.
     *
     * @param operationName the name of the operation to describe
     * @return Collection of operation description
     */
    public List<String> describeOperation(String operationName) {
        List<String> list = new ArrayList<String>();
        try {
            MBeanOperationInfo[] operations = beanInfo.getOperations();
            for (MBeanOperationInfo operation : operations) {
                if (operation.getName().equals(operationName)) {
                    list.add(describeOperation(operation));
                }
            }
        } catch (Exception e) {
            throwException("Could not describe operations matching name '" + operationName + "'. Reason: ", e);
        }
        return list;
    }

    /**
     * Description of the operation.
     *
     * @param operation the operation to describe
     * @return pretty-printed description
     */
    protected String describeOperation(MBeanOperationInfo operation) {
        StringBuilder buf = new StringBuilder();
        buf.append(operation.getReturnType())
                .append(" ")
                .append(operation.getName())
                .append("(");

        MBeanParameterInfo[] params = operation.getSignature();
        for (int j = 0; j < params.length; j++) {
            MBeanParameterInfo param = params[j];
            if (j != 0) {
                buf.append(", ");
            }
            buf.append(param.getType())
                    .append(" ")
                    .append(param.getName());
        }
        buf.append(")");
        return buf.toString();
    }

    /**
     * Return an end user readable representation of the underlying MBean
     *
     * @return the user readable description
     */
    @Override
    public String toString() {
        StringBuilder buf = new StringBuilder();
        buf.append("MBean Name:")
                .append("\n  ")
                .append(name.getCanonicalName())
                .append("\n  ");
        if (!listAttributeDescriptions().isEmpty()) {
            buf.append("\nAttributes:");
            for (String attrDesc : listAttributeDescriptions()) {
                buf.append("\n  ").append(attrDesc);
            }
        }
        if (!listOperationDescriptions().isEmpty()) {
            buf.append("\nOperations:");
            for (String attrDesc : listOperationDescriptions()) {
                buf.append("\n  ").append(attrDesc);
            }
        }
        return buf.toString();
    }

    private void throwException(String m, Exception e) {
        if (!ignoreErrors) {
            throw new GroovyRuntimeException(m + e, e);
        }
    }

    private void throwExceptionWithTarget(String m, MBeanException e) {
        if (!ignoreErrors) {
            throw new GroovyRuntimeException(m + e, e.getTargetException());
        }
    }
}
