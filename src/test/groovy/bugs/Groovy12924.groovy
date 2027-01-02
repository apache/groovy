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
package bugs

import groovy.transform.CompileStatic
import org.codehaus.groovy.control.CompilationUnit
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.tools.javac.JavaAwareCompilationUnit
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * Record components named {@code size}, {@code toList}, {@code toMap} or
 * (with {@code @RecordOptions(components = true)}) {@code components} must
 * keep their canonical component accessors rather than being clobbered by
 * generated {@code RecordTypeASTTransformation} helper methods.
 */
final class Groovy12924 {

    @Test
    void testSizeComponentSameType() {
        assertScript '''
            import groovy.transform.CompileStatic
            import groovy.transform.RecordOptions

            @RecordOptions(components = true)
            record PageReq(int page, int size) {}

            def p = new PageReq(0, 50)
            assert p.toString() == 'PageReq[page=0, size=50]'
            assert p.size() == 50
            assert p.size == 50
            assert p.toList() == [0, 50]
            assert p.toMap() == [page: 0, size: 50]
            assert p[1] == 50
            assert p.components() == new Tuple2<>(0, 50)

            def rc = PageReq.recordComponents[1]
            assert rc.name == 'size'
            assert rc.accessor != null
            assert rc.accessor.returnType == int
            assert rc.accessor.invoke(p) == 50

            @CompileStatic
            int checkStatic(PageReq req) {
                int a = req.size()
                int b = req.size
                assert a == 50 && b == 50
                assert req.toList() == [0, 50]
                assert req.toMap() == [page: 0, size: 50]
                assert req[1] == 50
                assert req.components().v2 == 50
                a
            }

            assert checkStatic(p) == 50
        '''
    }

    @Test
    void testSizeComponentDifferentTypes() {
        assertScript '''
            import groovy.transform.CompileStatic

            record StrSize(String size, String label) {}
            record FileInfo(String name, long size) {}

            def s = new StrSize('L', 'shirt')
            assert s.size() == 'L'
            assert s.size == 'L'
            assert s.toList() == ['L', 'shirt']
            assert s.toMap() == [size: 'L', label: 'shirt']
            assert s[0] == 'L'
            assert StrSize.recordComponents[0].accessor != null
            assert StrSize.recordComponents[0].accessor.returnType == String
            assert StrSize.recordComponents[0].accessor.invoke(s) == 'L'

            def f = new FileInfo('a.txt', 1024L)
            assert f.size() == 1024L
            assert f.size == 1024L
            assert f.toList() == ['a.txt', 1024L]
            assert f.toMap() == [name: 'a.txt', size: 1024L]
            assert FileInfo.recordComponents[1].accessor != null
            assert FileInfo.recordComponents[1].accessor.returnType == long
            assert FileInfo.recordComponents[1].accessor.invoke(f) == 1024L

            @CompileStatic
            List<Object> checkStatic(StrSize ss, FileInfo fi) {
                String sz = ss.size()
                String szProp = ss.size
                long bytes = fi.size()
                long bytesProp = fi.size
                assert sz == 'L' && szProp == 'L'
                assert bytes == 1024L && bytesProp == 1024L
                [sz, bytes]
            }

            assert checkStatic(s, f) == ['L', 1024L]
        '''
    }

    @Test
    void testToListComponent() {
        assertScript '''
            import groovy.transform.CompileStatic

            record Listed(List<String> toList, String label) {}
            record StrList(String toList, String label) {}

            def r = new Listed(['a', 'b'], 'ok')
            assert r.toList() == ['a', 'b']
            assert r.toList == ['a', 'b']
            assert r.size() == 2
            assert r.toMap() == [toList: ['a', 'b'], label: 'ok']
            assert r[0] == ['a', 'b']
            assert Listed.recordComponents[0].accessor != null
            assert Listed.recordComponents[0].accessor.invoke(r) == ['a', 'b']

            def s = new StrList('items', 'ok')
            assert s.toList() == 'items'
            assert s.toList == 'items'
            assert s.toMap() == [toList: 'items', label: 'ok']
            assert s[0] == 'items'
            assert StrList.recordComponents[0].accessor != null
            assert StrList.recordComponents[0].accessor.invoke(s) == 'items'

            @CompileStatic
            List<String> checkStatic(Listed l, StrList sl) {
                List<String> items = l.toList()
                List<String> itemsProp = l.toList
                String text = sl.toList()
                assert items == ['a', 'b'] && itemsProp == ['a', 'b'] && text == 'items'
                items
            }

            assert checkStatic(r, s) == ['a', 'b']
        '''
    }

    @Test
    void testToMapComponent() {
        assertScript '''
            import groovy.transform.CompileStatic

            record Mapped(Map<String, Integer> toMap, String label) {}
            record StrMap(String toMap, String label) {}

            def r = new Mapped([a: 1], 'ok')
            assert r.toMap() == [a: 1]
            assert r.toMap == [a: 1]
            assert r.size() == 2
            assert r.toList() == [[a: 1], 'ok']
            assert r[0] == [a: 1]
            assert Mapped.recordComponents[0].accessor != null
            assert Mapped.recordComponents[0].accessor.invoke(r) == [a: 1]

            def s = new StrMap('entries', 'ok')
            assert s.toMap() == 'entries'
            assert s.toMap == 'entries'
            assert s.toList() == ['entries', 'ok']
            assert s[0] == 'entries'
            assert StrMap.recordComponents[0].accessor != null
            assert StrMap.recordComponents[0].accessor.invoke(s) == 'entries'

            @CompileStatic
            Map<String, Integer> checkStatic(Mapped m, StrMap sm) {
                Map<String, Integer> entries = m.toMap()
                Map<String, Integer> entriesProp = m.toMap
                String text = sm.toMap()
                assert entries == [a: 1] && entriesProp == [a: 1] && text == 'entries'
                entries
            }

            assert checkStatic(r, s) == [a: 1]
        '''
    }

    @Test
    void testComponentsComponentWithRecordOptions() {
        assertScript '''
            import groovy.transform.CompileStatic
            import groovy.transform.RecordOptions

            @RecordOptions(components = true)
            record WithComps(String components, String label) {}

            def r = new WithComps('abc', 'ok')
            assert r.components() == 'abc'
            assert r.components == 'abc'
            assert r.size() == 2
            assert r.toList() == ['abc', 'ok']
            assert r.toMap() == [components: 'abc', label: 'ok']
            assert r[0] == 'abc'
            assert WithComps.recordComponents[0].accessor != null
            assert WithComps.recordComponents[0].accessor.returnType == String
            assert WithComps.recordComponents[0].accessor.invoke(r) == 'abc'

            @CompileStatic
            String checkStatic(WithComps w) {
                String a = w.components()
                String b = w.components
                assert a == 'abc' && b == 'abc'
                a
            }

            assert checkStatic(r) == 'abc'
        '''
    }

    @Test
    void testAllFourCollidingComponentsTogether() {
        assertScript '''
            import groovy.transform.CompileStatic
            import groovy.transform.RecordOptions

            @RecordOptions(components = true, copyWith = true)
            record AllFour(int size, List<String> toList, Map<String, Integer> toMap, String components) {}

            def r = new AllFour(7, ['x'], [k: 1], 'parts')
            assert r.size() == 7
            assert r.toList() == ['x']
            assert r.toMap() == [k: 1]
            assert r.components() == 'parts'
            assert [r[0], r[1], r[2], r[3]] == [7, ['x'], [k: 1], 'parts']
            assert AllFour.recordComponents.every { it.accessor != null }
            assert AllFour.recordComponents.collect { it.accessor.invoke(r) } == [7, ['x'], [k: 1], 'parts']

            def updated = r.copyWith(size: 99)
            assert updated.size() == 99
            assert updated.toList() == ['x']

            @CompileStatic
            AllFour checkStatic(AllFour x) {
                assert x.size() == 7
                assert x.toList() == ['x']
                assert x.toMap() == [k: 1]
                assert x.components() == 'parts'
                x.copyWith(size: 42)
            }

            assert checkStatic(r).size() == 42
        '''
    }

    @Test
    void testEmulatedRecordAndRecordTypeAnnotation() {
        assertScript '''
            import groovy.transform.CompileStatic
            import groovy.transform.RecordOptions
            import groovy.transform.RecordType
            import groovy.transform.RecordTypeMode

            @RecordOptions(mode = RecordTypeMode.EMULATE, components = true)
            record Emulated(int size, List<String> toList, Map<String, Integer> toMap, String components) {}

            @RecordType
            class Annotated {
                String size
                String label
            }

            def e = new Emulated(9, ['a'], [x: 2], 'c')
            assert e.size() == 9
            assert e.toList() == ['a']
            assert e.toMap() == [x: 2]
            assert e.components() == 'c'
            assert [e[0], e[1], e[2], e[3]] == [9, ['a'], [x: 2], 'c']

            def a = new Annotated('XL', 'coat')
            assert a.size() == 'XL'
            assert a.size == 'XL'
            assert a.toList() == ['XL', 'coat']
            assert a.toMap() == [size: 'XL', label: 'coat']

            @CompileStatic
            String checkStatic(Emulated em, Annotated an) {
                assert em.size() == 9
                assert em.toList() == ['a']
                assert em.toMap() == [x: 2]
                assert em.components() == 'c'
                an.size()
            }

            assert checkStatic(e, a) == 'XL'
        '''
    }

    @Test
    void testNonCollidingHelpersAndStaticProperty() {
        assertScript '''
            import groovy.transform.CompileStatic
            import groovy.transform.RecordOptions

            record WithStaticProp(int x) {
                static int size = 99
            }

            @RecordOptions(copyWith = true)
            record OneArgHelpers(String getAt, String copyWith) {}

            record CustomAccessor(int size, String label) {
                int size() { this.size * 2 }
            }

            // Static property is not a record component, so size() helper is still generated.
            assert new WithStaticProp(5).size() == 1
            assert WithStaticProp.size == 99

            // getAt(int) and copyWith(Map) take 1 arg and do not collide with 0-arg component accessors.
            def o = new OneArgHelpers('first', 'second')
            assert o.getAt() == 'first'
            assert o.copyWith() == 'second'
            assert o[0] == 'first'
            assert o[1] == 'second'
            assert o.copyWith(getAt: 'changed').getAt() == 'changed'

            // Hand-written accessor still takes precedence.
            assert new CustomAccessor(7, 'box').size() == 14

            @CompileStatic
            void checkStatic() {
                assert new WithStaticProp(5).size() == 1
                def h = new OneArgHelpers('a', 'b')
                assert h.getAt() == 'a'
                assert h.copyWith() == 'b'
                assert h.copyWith(copyWith: 'c').copyWith() == 'c'
                assert new CustomAccessor(7, 'box').size() == 14
            }
            checkStatic()
        '''
    }

    @Test
    void testPrecompiledRecordFromCompileStatic() {
        def sourceDir = File.createTempDir()
        def targetDir = File.createTempDir()
        try {
            new File(sourceDir, 'Records.groovy').write '''
                package demo
                record PageReq(int page, int size) {}
                record StrSize(String size, String label) {}
                record Listed(List<String> toList, String label) {}
            '''
            def config = new CompilerConfiguration(targetDirectory: targetDir)
            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new CompilationUnit(config, null, loader)
            cu.addSources(new File(sourceDir, 'Records.groovy'))
            cu.compile()

            def shell = GroovyShell.withConfig {
                ast(CompileStatic)
            }
            shell.classLoader.addClasspath(targetDir.absolutePath)
            assertScript shell, '''
                import demo.Listed
                import demo.PageReq
                import demo.StrSize

                def p = new PageReq(0, 50)
                assert p.size() == 50
                assert p.size == 50

                def s = new StrSize('L', 'shirt')
                assert s.size() == 'L'
                assert s.size == 'L'

                def l = new Listed(['a', 'b'], 'ok')
                assert l.toList() == ['a', 'b']
                assert l.toList == ['a', 'b']
            '''
        } finally {
            sourceDir.deleteDir()
            targetDir.deleteDir()
        }
    }

    @Test
    void testJointCompilationNativeAndEmulatedRecords() {
        def sourceDir = File.createTempDir()
        def targetDir = File.createTempDir()
        try {
            new File(sourceDir, 'Records.groovy').write '''
                package demo
                import groovy.transform.RecordOptions
                import groovy.transform.RecordType
                import groovy.transform.RecordTypeMode

                record PageReq(int page, int size) {}
                record StrSize(String size, String label) {}
                record Listed(List<String> toList, String label) {}

                @RecordType
                @RecordOptions(mode = RecordTypeMode.EMULATE, components = true)
                class EmulatedBox {
                    String size
                    List<String> toList
                    Map<String, Integer> toMap
                    String components
                }
            '''
            new File(sourceDir, 'JavaCaller.java').write '''
                package demo;

                import java.util.List;
                import java.util.Map;

                public class JavaCaller {
                    public static int pageReqSize(PageReq p) {
                        return p.size();
                    }
                    public static String strSize(StrSize s) {
                        return s.size();
                    }
                    public static List<String> listedItems(Listed l) {
                        return l.toList();
                    }
                    public static String emulatedSummary(EmulatedBox b) {
                        return b.size() + ":" + b.toList().size() + ":" + b.toMap().size() + ":" + b.components();
                    }
                }
            '''

            def config = new CompilerConfiguration(
                targetDirectory: targetDir,
                targetBytecode: '17',
                jointCompilationOptions: [memStub: true]
            )
            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(
                new File(sourceDir, 'Records.groovy'),
                new File(sourceDir, 'JavaCaller.java')
            )
            cu.compile()

            loader.addClasspath(targetDir.absolutePath)
            def pageReq = loader.loadClass('demo.PageReq').getConstructor(int, int).newInstance(0, 50)
            def strSize = loader.loadClass('demo.StrSize').getConstructor(String, String).newInstance('L', 'shirt')
            def listed = loader.loadClass('demo.Listed').getConstructor(List, String).newInstance(['a', 'b'], 'ok')
            def emulated = loader.loadClass('demo.EmulatedBox')
                .getConstructor(String, List, Map, String)
                .newInstance('M', ['x', 'y'], [k: 1], 'parts')
            def caller = loader.loadClass('demo.JavaCaller')

            assert caller.pageReqSize(pageReq) == 50
            assert caller.strSize(strSize) == 'L'
            assert caller.listedItems(listed) == ['a', 'b']
            assert caller.emulatedSummary(emulated) == 'M:2:1:parts'
        } finally {
            sourceDir.deleteDir()
            targetDir.deleteDir()
        }
    }
}
