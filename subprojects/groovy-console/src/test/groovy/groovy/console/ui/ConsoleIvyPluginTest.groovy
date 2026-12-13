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
package groovy.console.ui

import groovy.grape.Grape
import org.apache.ivy.core.event.download.PrepareDownloadEvent
import org.apache.ivy.core.event.resolve.StartResolveEvent
import org.apache.ivy.core.module.descriptor.Artifact
import org.apache.ivy.core.module.descriptor.DefaultArtifact
import org.apache.ivy.core.module.descriptor.DefaultDependencyDescriptor
import org.apache.ivy.core.module.descriptor.DefaultModuleDescriptor
import org.apache.ivy.core.module.id.ModuleRevisionId
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

import javax.swing.JLabel
import java.util.prefs.Preferences

/**
 * The console reports the progress of grabs made with the Ivy engine in its status bar.
 */
class ConsoleIvyPluginTest {

    private Preferences previousPrefs
    private Preferences testPrefs
    private Console console

    @BeforeEach
    void setUp() {
        previousPrefs = Console.prefs
        testPrefs = Preferences.userRoot().node('groovy/console/ivy-plugin-test')
        testPrefs.clear()
        Console.prefs = testPrefs
        console = new Console()
        console.statusLabel = new JLabel()
    }

    @AfterEach
    void tearDown() {
        if (console != null) {
            Console.consoleControllers.remove(console)
        }
        Console.prefs = previousPrefs
        testPrefs?.removeNode()
    }

    // GROOVY-12848
    @Test
    void testResolveAndDownloadAreShownInTheStatusBar() {
        def engine = Grape.instance
        assert engine.class.name == 'groovy.grape.ivy.GrapeIvy'
        def eventManager = engine.ivyInstance.eventManager
        def mrid = ModuleRevisionId.newInstance('org.example', 'grabbed', '1.0')

        def md = DefaultModuleDescriptor.newDefaultInstance(ModuleRevisionId.newInstance('caller', 'script', 'working'))
        md.addDependency(new DefaultDependencyDescriptor(mrid, false))
        eventManager.fireIvyEvent(new StartResolveEvent(md, ['default'] as String[]))
        assert console.statusLabel.text == "Resolving ${md.dependencies[0]} ..."

        Artifact artifact = new DefaultArtifact(mrid, new Date(), 'grabbed', 'jar', 'jar')
        eventManager.fireIvyEvent(new PrepareDownloadEvent([artifact] as Artifact[]))
        assert console.statusLabel.text == "Downloading artifact $artifact ..."
    }
}
