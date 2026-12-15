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
package groovy.ui;

import groovy.lang.GroovyCodeSource;
import groovy.lang.GroovyRuntimeException;
import groovy.lang.GroovyShell;
import groovy.lang.Script;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Pattern;

/**
 * Simple server that executes supplied script against a socket.
 * <p>
 * Typically this is used from the groovy command line agent but it can be
 * invoked programmatically. To run this program from the command line please
 * refer to the command line documentation at
 * <a href="http://docs.groovy-lang.org/docs/latest/html/documentation/#_running_groovy_from_the_commandline">
 * Running Groovy from the commandline</a>.
 * <p>
 * Here is an example of how to use this class to open a listening socket on the server,
 * listen for incoming data, and then echo the data back to the client in reverse order:
 * <pre>
 * new GroovySocketServer(
 *         new GroovyShell(),      // evaluator
 *         false,                  // is not a file
 *         "println line.reverse()",         // script to evaluate
 *         true,                   // return result to client
 *         1960)                   //port
 * </pre>
 * There are several variables in the script binding:
 * <ul>
 * <li>line - The data from the socket</li>
 * <li>out - The output PrintWriter, should you need it for some reason.</li>
 * <li>socket - The socket, should you need it for some reason.</li>
 * </ul>
 * <p>
 * The constructors that take a port bind the listening socket to the loopback
 * address, so only clients on the same host can connect. To accept connections
 * from other hosts, pass an explicit {@link InetSocketAddress}; note that doing
 * so exposes the script to any peer that can reach the port, and this class
 * performs no authentication of its own.
 */
public class GroovySocketServer implements Runnable {
    private final InetSocketAddress bindAddress;
    private final GroovyShell groovy;
    private final GroovyCodeSource source;
    private final boolean autoOutput;
    private static int counter;

    /**
     * This creates and starts the socket server on a new Thread. There is no need to call run or spawn
     * a new thread yourself.
     * @param groovy
     *       The GroovyShell object that evaluates the incoming text. If you need additional classes in the
     *       classloader then configure that through this object.
     * @param isScriptFile
     *       Whether the incoming socket data String will be a script or a file path.
     * @param scriptFilenameOrText
     *       This will be a groovy script or a file location depending on the argument isScriptFile.
     * @param autoOutput
     *       whether output should be automatically echoed back to the client
     * @param port
     *       the port to listen on, bound to the loopback address
     *
     */
    public GroovySocketServer(GroovyShell groovy, boolean isScriptFile, String scriptFilenameOrText, boolean autoOutput, int port) {
        this(groovy, getCodeSource(isScriptFile, scriptFilenameOrText), autoOutput, port);
    }

    private static GroovyCodeSource getCodeSource(boolean scriptFile, String scriptFilenameOrText) {
        if (scriptFile) {
            try {
                if (isScriptUri(scriptFilenameOrText)) {
                    return new GroovyCodeSource(new URI(scriptFilenameOrText));
                }
                return new GroovyCodeSource(GroovyMain.searchForGroovyScriptFile(scriptFilenameOrText));
            } catch (IOException e) {
                throw new GroovyRuntimeException("Unable to get script from: " + scriptFilenameOrText, e);
            } catch (URISyntaxException e) {
                throw new GroovyRuntimeException("Unable to get script from URI: " + scriptFilenameOrText, e);
            }
        } else {
            // We could jump through some hoops to have GroovyShell make our script name, but that seems unwarranted.
            // If we *did* jump through that hoop then we should probably change the run loop to not recompile
            // the script on every iteration since the script text can't change (the reason for the recompilation).
            GroovyCodeSource source = new GroovyCodeSource(scriptFilenameOrText, generateScriptName(), GroovyShell.DEFAULT_CODE_BASE);
            source.setNameGenerated(true);
            return source;
        }
    }

    private static synchronized String generateScriptName() {
        return "ServerSocketScript" + (++counter) + ".groovy";
    }


    // RFC2396
    // scheme        = alpha *( alpha | digit | "+" | "-" | "." )
    private static final Pattern URI_PATTERN = Pattern.compile("\\p{Alpha}[-+.\\p{Alnum}]*:.*");

    /**
     * True for a hierarchical URI such as {@code file:} or {@code http:}.
     * A Windows drive path ({@code C:\...} or {@code C:/...}) matches a naive
     * scheme pattern but is a filesystem path, so it is opened as a file.
     */
    private static boolean isScriptUri(final String value) {
        if (value.length() >= 2 && Character.isLetter(value.charAt(0)) && value.charAt(1) == ':') {
            return false;
        }
        return URI_PATTERN.matcher(value).matches();
    }

    /**
    * This creates and starts the socket server on a new Thread. There is no need to call run or spawn
    * a new thread yourself.
    * @param groovy
    *       The GroovyShell object that evaluates the incoming text. If you need additional classes in the
    *       classloader then configure that through this object.
    * @param source
    *       GroovyCodeSource for the Groovy script
    * @param autoOutput
    *       whether output should be automatically echoed back to the client
    * @param port
    *       the port to listen on, bound to the loopback address
    * @since 2.3.0
    */
    public GroovySocketServer(GroovyShell groovy, GroovyCodeSource source, boolean autoOutput, int port) {
        this(groovy, source, autoOutput, new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
    }

    /**
    * This creates and starts the socket server on a new Thread. There is no need to call run or spawn
    * a new thread yourself.
    * <p>
    * Binding to anything other than a loopback address accepts connections from other hosts. The
    * script is run once per line received, and this class performs no authentication, so the port
    * should be reachable only by peers the script is prepared to serve.
    * @param groovy
    *       The GroovyShell object that evaluates the incoming text. If you need additional classes in the
    *       classloader then configure that through this object.
    * @param source
    *       GroovyCodeSource for the Groovy script
    * @param autoOutput
    *       whether output should be automatically echoed back to the client
    * @param bindAddress
    *       the address and port to listen on
    * @since 6.0.0
    */
    public GroovySocketServer(GroovyShell groovy, GroovyCodeSource source, boolean autoOutput, InetSocketAddress bindAddress) {
        this.groovy = groovy;
        this.source = source;
        this.autoOutput = autoOutput;
        if (bindAddress.isUnresolved()) {
            throw new IllegalArgumentException("Cannot listen on unresolved address: " + bindAddress);
        }
        this.bindAddress = bindAddress;
        new Thread(this).start();
    }

    /**
     * Reports where the server is listening, once it is. Reporting the requested address before
     * binding would announce a server that failed to start, and would name port 0 rather than the
     * one the system chose for it.
     *
     * @param serverSocket the bound socket
     */
    private static void announce(ServerSocket serverSocket) {
        InetAddress host = serverSocket.getInetAddress();
        String where = host.isAnyLocalAddress() ? "all interfaces" : host.getHostAddress();
        System.out.println("groovy is listening on " + where + " port " + serverSocket.getLocalPort());
        if (!host.isLoopbackAddress()) {
            System.out.println("warning: this port accepts connections from other hosts and is not authenticated");
        }
    }

    /**
    * Runs this server. There is typically no need to call this method, as the object's constructor
    * creates a new thread and runs this object automatically.
    */
    @Override
    public void run() {
        try (ServerSocket serverSocket = new ServerSocket(bindAddress.getPort(), 0, bindAddress.getAddress())) {
            announce(serverSocket);
            while (true) {
                new GroovyClientConnection(parseForConnection(groovy, source), autoOutput, serverSocket.accept());
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Compiles the script for the next connection.
     * <p>
     * A script per connection, so that one connection cannot leave state behind for
     * the next. The source itself is read once, when the code source is built, so
     * this recompiles the same text every time rather than picking up an edit.
     * <p>
     * The shell's class loader keeps every class it defines, so the shell's caches are
     * cleared once the script is created: the class stays loaded while its connection
     * holds the script, and can be collected after that.
     *
     * @param groovy the shell to compile with
     * @param source the script source
     * @return the script for the next connection
     */
    static Script parseForConnection(GroovyShell groovy, GroovyCodeSource source) {
        Script script = groovy.parse(source);
        groovy.resetLoadedClasses();
        return script;
    }

    /**
     * Handles a single client connection.
     */
    static class GroovyClientConnection implements Runnable {
        private Script script;
        private Socket socket;
        private BufferedReader reader;
        private PrintWriter writer;
        private boolean autoOutputFlag;

        /**
         * Creates and starts a client connection handler.
         *
         * @param script the script to execute per line
         * @param autoOutput whether non-null results should be written automatically
         * @param socket the client socket
         * @throws IOException if the socket streams cannot be opened
         */
        GroovyClientConnection(Script script, boolean autoOutput,Socket socket) throws IOException {
            this.script = script;
            this.autoOutputFlag = autoOutput;
            this.socket = socket;
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            writer = new PrintWriter(socket.getOutputStream());
            new Thread(this, "Groovy client connection - " + socket.getInetAddress().getHostAddress()).start();
        }
        /**
         * Processes incoming client lines until the connection closes.
         */
        @Override
        public void run() {
            try {
                String line;
                script.setProperty("out", writer);
                script.setProperty("socket", socket);
                script.setProperty("init", Boolean.TRUE);
                while ((line = reader.readLine()) != null) {
                    // System.out.println(line);
                    script.setProperty("line", line);
                    Object o = script.run();
                    script.setProperty("init", Boolean.FALSE);
                    if (o != null) {
                        if ("success".equals(o)) {
                            break; // to close sockets gracefully etc...
                        } else {
                            if (autoOutputFlag) {
                                writer.println(o);
                            }
                        }
                    }
                    writer.flush();
                }
            } catch (IOException e) {
                e.printStackTrace();
            } finally {
                try {
                    writer.flush();
                    writer.close();
                } finally {
                    try {
                        socket.close();
                    } catch (IOException e3) {
                        e3.printStackTrace();
                    }
                }
            }
        }
    }
}
