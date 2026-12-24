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
package org.apache.groovy.nio.extensions

import groovy.io.FileType
import org.opentest4j.TestAbortedException
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

class NioExtensionsTest extends Specification {

    @TempDir
    private File tempDir

    private File tempFile

    def setup() {
        tempFile = File.createTempFile('temp', '.ext')
        tempFile.deleteOnExit()
    }

    def testShouldAppendByteArrayToFile() {
        when:
        def path = tempFile.toPath()
        path.write('Hello')
        byte[] bytes = ' World'.bytes
        path.append(bytes)

        then:
        path.text == 'Hello World'
    }

    def testShouldAppendStringToFileUsingDefaultEncoding() {
        when:
        def path = tempFile.toPath()
        path.write('Hello')
        path.append(' World')

        then:
        path.text == 'Hello World'
    }

    def testShouldAppendTextSuppliedByReaderToFileUsingDefaultEncoding() {
        when:
        def path = tempFile.toPath()
        path.write('Hello')
        Reader reader = new StringReader(' World')
        path.append(reader)

        then:
        path.text == 'Hello World'
    }

    def testShouldAppendTextSuppliedByWriterToFileUsingDefaultEncoding() {
        when:
        def path = tempFile.toPath()
        path.write('Hello')
        Writer writer = new StringWriter()
        writer.append(' World')
        path.append(writer)

        then:
        path.text == 'Hello World'
    }

    def testShouldAppendStringToFileUsingSpecifiedEncoding() {
        when:
        def path = tempFile.toPath()
        String encoding = 'UTF-8'
        path.write('؁', encoding)
        path.append(' ؁', encoding)

        then:
        path.getText(encoding) == '؁ ؁'
    }

    def testShouldAppendTextSuppliedByReaderToFileUsingSpecifiedEncoding() {
        when:
        def path = tempFile.toPath()
        String encoding = 'UTF-8'
        path.write('؁', encoding)
        Reader reader = new CharArrayReader([' ', '؁'] as char[])
        path.append(reader, encoding)

        then:
        path.getText(encoding) == '؁ ؁'
    }

    def testShouldAppendTextSuppliedByWriterToFileUsingSpecifiedEncoding() {
        when:
        def path = tempFile.toPath()
        String encoding = 'UTF-8'
        path.write('؁', encoding)
        Writer writer = new CharArrayWriter()
        writer.append(' ')
        writer.append('؁')
        path.append(writer, encoding)

        then:
        path.getText(encoding) == '؁ ؁'
    }

    def testShouldAppendStringToFileUsingSpecifiedEncodingWithBom() {
        when:
        def path = tempFile.toPath()
        Files.delete(path)
        String encoding = 'UTF-16LE'
        path.write('؁', encoding, true)
        path.append(' ؁', encoding, true)

        then:
        byte[] bytes = NioExtensions.getBytes(path)
        bytes[0] == -1 as byte
        bytes[1] == -2 as byte
        String string = path.getText(encoding)
        string.substring(1, string.size()) == '؁ ؁'
    }

    def testShouldAppendTextSuppliedByReaderToFileUsingSpecifiedEncodingWithBom() {
        when:
        def path = tempFile.toPath()
        Files.delete(path)
        String encoding = 'UTF-16LE'
        path.write('؁', encoding, true)
        Reader reader = new CharArrayReader([' ', '؁'] as char[])
        path.append(reader, encoding, true)

        then:
        byte[] bytes = NioExtensions.getBytes(path)
        bytes[0] == -1 as byte
        bytes[1] == -2 as byte
        String string = path.getText(encoding)
        string.substring(1, string.size()) == '؁ ؁'
    }

    def testShouldAppendTextSuppliedByWriterToFileUsingSpecifiedEncodingWithBom() {
        when:
        def path = tempFile.toPath()
        Files.delete(path)
        String encoding = 'UTF-16LE'
        path.write('؁', encoding, true)
        Writer writer = new CharArrayWriter()
        writer.append(' ')
        writer.append('؁')
        path.append(writer, encoding, true)

        then:
        byte[] bytes = NioExtensions.getBytes(path)
        bytes[0] == -1 as byte
        bytes[1] == -2 as byte
        String string = path.getText(encoding)
        string.substring(1, string.size()) == '؁ ؁'
    }

    // GROOVY-12930
    def testShouldWriteBomWhenAppendingToNewFileUsingSpecifiedEncoding() {
        given:
        def path = tempFile.toPath()
        Writer writer = new CharArrayWriter()
        writer.append('\u0601')

        when:
        Files.delete(path)
        path.append(new StringReader('\u0601'), encoding, true)

        then:
        path.bytes == expected as byte[]

        when:
        Files.delete(path)
        path.append(writer, encoding, true)

        then:
        path.bytes == expected as byte[]

        where:
        encoding   | expected
        'UTF-16LE' | [-1, -2, 1, 6]
        'UTF-16BE' | [-2, -1, 6, 1]
    }

    // GROOVY-12930
    def testNewWriterShouldWriteBomForNewFileUsingSpecifiedEncoding() {
        given:
        def path = tempFile.toPath()
        Files.delete(path)

        when:
        path.newWriter(encoding, append, true).withCloseable { it.write('\u0601') }

        then:
        path.bytes == expected as byte[]

        where:
        encoding   | append | expected
        'UTF-16LE' | true   | [-1, -2, 1, 6]
        'UTF-16LE' | false  | [-1, -2, 1, 6]
        'UTF-16BE' | true   | [-2, -1, 6, 1]
        'UTF-16BE' | false  | [-2, -1, 6, 1]
    }

    def testPathSize() {
        when:
        def str = 'Hello world!'
        def path = tempFile.toPath()
        Files.copy(new ByteArrayInputStream(str.getBytes()), path, StandardCopyOption.REPLACE_EXISTING)

        then:
        path.size() == str.size()
    }

    def testPathName() {
        when:
        def file = new File(tempFile, 'gradle.properties')
        def dir = new File(tempFile, 'properties')

        then:
        file.name == file.toPath().name
        dir.name == dir.toPath().name
    }

    def testPathExtension() {
        when:
        def filePath = new File(tempFile, 'gradle.properties').toPath()
        def dirPath = new File(tempFile, 'properties').toPath()

        then:
        filePath.extension == 'properties'
        dirPath.extension == ""
    }

    def testPathBaseName() {
        when:
        def filePath = new File(tempFile, 'gradle.properties').toPath()
        def dirPath = new File(tempFile, 'properties').toPath()

        then:
        filePath.baseName == 'gradle'
        dirPath.baseName == 'properties'
    }

    def testNewObjectOutputStream() {
        setup:
        def str = 'Hello world!'
        def path = tempFile.toPath()

        when:
        def outputStream = path.newObjectOutputStream()
        outputStream.writeObject(str)
        outputStream.close()
        def inputStream = new ObjectInputStream(new FileInputStream(path.toFile()))

        then:
        inputStream.readObject() == str

        cleanup:
        inputStream?.close()
    }

    def testNewObjectInputStream() {
        setup:
        def str = 'Hello world!'
        def path = tempFile.toPath()
        def outputStream = new ObjectOutputStream(new FileOutputStream(path.toFile()))
        outputStream.writeObject(str)
        outputStream.close()

        when:
        def inputStream = path.newObjectInputStream()

        then:
        inputStream.readObject() == str

        cleanup:
        inputStream.close()
    }

    def testEachObject() {
        setup:
        def str1 = 'alpha'
        def str2 = 'beta'
        def str3 = 'delta'
        def path = tempFile.toPath()
        def stream = new ObjectOutputStream(new FileOutputStream(path.toFile()))
        stream.writeObject(str1)
        stream.writeObject(str2)
        stream.writeObject(str3)
        stream.close()

        when:
        def list = []
        path.eachObject { list << it }

        then:
        list == [str1, str2, str3]
    }

    def testReadLines() {
        setup:
        tempFile.text = 'alpha\nbeta\ndelta'

        when:
        def lines = tempFile.toPath().readLines()

        then:
        lines == ['alpha', 'beta', 'delta']
    }

    def testNewReader() {
        setup:
        def str = 'Hello world!'
        tempFile.text = str

        when:
        def reader = tempFile.toPath().newReader()
        def line = reader.readLine()

        then:
        line == str
        reader.readLine() == null
    }

    def testGetBytes() {
        when:
        tempFile.text = 'Hello world!'

        then:
        tempFile.toPath().getBytes() == 'Hello world!'.getBytes()
    }

    def testSetBytes() {
        when:
        tempFile.text = 'Hello world!'
        tempFile.toPath().setBytes('Ciao mundo!'.getBytes())

        then:
        tempFile.text == 'Ciao mundo!'
    }

    def testSetText() {
        when:
        tempFile.toPath().setText('Ciao mundo!')
        // invoke twice to make sure that the content is truncated by the setText method
        tempFile.toPath().setText('Hello world!')

        then:
        tempFile.text == 'Hello world!'
    }

    def testWrite() {
        when:
        def str = 'Hello world!'
        tempFile.toPath().write(str)

        then:
        tempFile.text == 'Hello world!'
    }

    def testWriteWithEncoding() {
        when:
        def str = 'Hello world!'
        tempFile.toPath().write('Ciao mundo!')
        tempFile.toPath().write(str, 'UTF-8')

        then:
        tempFile.text == str
    }

    def testWriteWithEncodingAndBom() {
        when:
        def str = '؁'
        tempFile.toPath().write(str, 'UTF-16LE', true)

        then:
        assert tempFile.getBytes() == [-1, -2, 1, 6] as byte[]
    }

    def testAppendObject() {
        setup:
        tempFile.text = 'alpha'

        when:
        tempFile.toPath().append('-gamma')

        then:
        tempFile.text == 'alpha-gamma'
    }

    def testAppendBytes() {
        setup:
        tempFile.text = 'alpha'

        when:
        tempFile.toPath().append('-beta'.getBytes())

        then:
        tempFile.text == 'alpha-beta'
    }

    def testAppendInputStream() {
        setup:
        tempFile.text = 'alpha'

        when:
        tempFile.toPath().append(new ByteArrayInputStream('-delta'.getBytes()))

        then:
        tempFile.text == 'alpha-delta'
    }

    def testLeftShift() {
        setup:
        def path = tempFile.toPath()

        when:
        path << 'Hello '
        path << 'world!'

        then:
        path.text == 'Hello world!'
    }

    def testEachFile() {
        setup:
        def folder = tempDir.toPath()
        def file1 = Files.createTempFile(folder, 'file_1_', null)
        def file2 = Files.createTempFile(folder, 'file_2_', null)
        def file3 = Files.createTempFile(folder, 'file_X_', null)
        def sub1 = Files.createTempDirectory(folder, 'sub1_')
        def file4 = Files.createTempFile(sub1, 'file_4_', null)
        def file5 = Files.createTempFile(sub1, 'file_5_', null)
        def sub2 = Files.createTempDirectory(sub1, 'sub2_')
        def file6 = Files.createTempFile(sub2, 'file_6_', null)

        when:
        def result1 = []
        folder.eachFile { result1 << it }

        then:
        result1.sort() == [file1, file2, file3, sub1].sort()

        when:
        def result2 = []
        folder.eachFile(FileType.FILES) { result2 << it }

        then:
        result2.sort() == [file1, file2, file3].sort()

        when:
        def result3 = []
        folder.eachFile(FileType.DIRECTORIES) { result3 << it }

        then:
        result3 == [sub1]

        when:
        def result4 = []
        folder.eachFileMatch(FileType.FILES, ~/file_\d_.*/) { result4 << it }

        then:
        result4.sort() == [file1, file2].sort()

        when:
        def result5 = []
        folder.eachFileMatch(FileType.DIRECTORIES, ~/sub\d_.*/) { result5 << it }

        then:
        result5 == [sub1]

        when:
        def result6 = []
        folder.eachFileRecurse(FileType.FILES) { result6 << it }

        then:
        result6.sort() == [file1, file2, file3, file4, file5, file6].sort()

        when:
        def result7 = []
        folder.eachFileRecurse(FileType.DIRECTORIES) { result7 << it }

        then:
        result7.sort() == [sub1, sub2].sort()
    }

    def testEachDir() {
        setup:
        def folder = tempDir.toPath()
        def sub1 = Files.createTempDirectory(folder, 'sub_1_')
        def sub2 = Files.createTempDirectory(folder, 'sub_2_')
        def sub3 = Files.createTempDirectory(folder, 'sub_X_')
        def sub4 = Files.createTempDirectory(sub2, 'sub_2_4_')
        def sub5 = Files.createTempDirectory(sub2, 'sub_2_5_')
        Files.createTempFile(folder, 'file1', null)
        Files.createTempFile(folder, 'file2', null)

        when:
        def result1 = []
        folder.eachDir { result1 << it }

        then:
        result1.sort() == [sub1, sub2, sub3].sort()

        when:
        def result2 = []
        folder.eachDirMatch(~/sub_\d_.*+/) { result2 << it }

        then:
        result2.sort() == [sub1, sub2].sort()

        when:
        def result3 = []
        folder.eachDirRecurse { result3 << it }

        then:
        result3.sort() == [sub1, sub2, sub3, sub4, sub5].sort()
    }

    def testAppendUTF16LE() {
        setup:
        def path = tempFile.toPath()
        Files.delete(path)
        def file = File.createTempFile('temp2', '.ext')
        file.delete()
        file.deleteOnExit()
        def str = 'Hello world!'

        // save using a File, thus uses ResourcesGroovyMethods
        when:
        file.append(str, 'UTF-16LE')

        then:
        file.getText('UTF-16LE') == str

        // now test append method using the Path
        when:
        path.append(str, 'UTF-16LE')

        then:
        path.getText('UTF-16LE') == str
        file.toPath().getText('UTF-16LE') == str

        // append the content of a reader, thus using the 'appendBuffered' version
        when:
        path.append(new StringReader(' - Hola Mundo!'), 'UTF-16LE')

        then:
        path.getText('UTF-16LE') == 'Hello world! - Hola Mundo!'
    }

    def testWriteUTF16LE() {
        setup:
        def path = tempFile.toPath()
        def str = 'Hello world!'

        when:
        path.write(str, 'UTF-16LE')

        then:
        path.getText('UTF-16LE') == str
    }

    def testWriteUTF16LEWithBom() {
        setup:
        def path = tempFile.toPath()
        def str = 'Hello world!'

        when:
        path.write(str, 'UTF-16LE', true)

        then:
        assert NioExtensions.getBytes(path) == [-1, -2, 72, 0, 101, 0, 108, 0, 108, 0, 111, 0, 32, 0, 119, 0, 111, 0, 114, 0, 108, 0, 100, 0, 33, 0] as byte[]
    }

    def testWriteUTF16BE() {
        setup:
        def path = tempFile.toPath()
        def str = 'Hello world!'

        when:
        path.write(str, 'UTF-16BE')

        then:
        path.getText('UTF-16BE') == str
    }

    def testWriteUTF16BEWithBom() {
        setup:
        def path = tempFile.toPath()
        def str = 'Hello world!'

        when:
        path.write(str, 'UTF-16BE', true)

        then:
        assert NioExtensions.getBytes(path) == [-2, -1, 0, 72, 0, 101, 0, 108, 0, 108, 0, 111, 0, 32, 0, 119, 0, 111, 0, 114, 0, 108, 0, 100, 0, 33] as byte[]
    }

    def testAsBoolean() {
        setup:
        def path = tempFile.toPath()

        when:
        path.write('Some text')

        then:
        assert path

        when:
        Files.delete(path)

        then:
        assert !path
    }

    def testDeleteDirDoesNotFollowSymlink() {
        setup:
        def base = Files.createTempDirectory(tempDir.toPath(), 'symlink_')
        def outside = Files.createDirectory(base.resolve('outside'))
        def survivor = outside.resolve('survivor.txt')
        Files.write(survivor, 'keep'.bytes)
        def tree = Files.createDirectory(base.resolve('tree'))
        def link = tree.resolve('link')
        try {
            Files.createSymbolicLink(link, outside)
        } catch (IOException | UnsupportedOperationException e) {
            throw new TestAbortedException("symbolic links not supported on this platform: $e")
        }

        when:
        def result = tree.deleteDir()

        then:
        result
        !Files.exists(tree)
        Files.exists(survivor)
        new String(Files.readAllBytes(survivor)) == 'keep'
    }

    def testDeleteDirOnSymlinkDoesNotFollowIntoTarget() {
        setup:
        def base = Files.createTempDirectory(tempDir.toPath(), 'symlinkSelf_')
        def outside = Files.createDirectory(base.resolve('outside'))
        def survivor = outside.resolve('survivor.txt')
        Files.write(survivor, 'keep'.bytes)
        def link = base.resolve('link')
        try {
            Files.createSymbolicLink(link, outside)
        } catch (IOException | UnsupportedOperationException e) {
            throw new TestAbortedException("symbolic links not supported on this platform: $e")
        }

        when:
        def result = link.deleteDir()

        then:
        result
        !Files.exists(link, LinkOption.NOFOLLOW_LINKS)
        Files.exists(outside)
        Files.exists(survivor)
        new String(Files.readAllBytes(survivor)) == 'keep'
    }
}
