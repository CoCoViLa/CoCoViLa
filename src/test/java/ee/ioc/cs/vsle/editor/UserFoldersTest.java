package ee.ioc.cs.vsle.editor;

/*-
 * #%L
 * CoCoViLa
 * %%
 * Copyright (C) 2003 - 2017 Institute of Cybernetics at Tallinn University of Technology
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UserFoldersTest {

    private static final Path HOME = Path.of( "/h" );
    private static final Path START = Path.of( "/start" );

    @TempDir
    Path temp;

    private static UserFolders on( String osName, Map<String, String> env ) {
        return new UserFolders( osName, env, HOME, START );
    }

    @Test
    void settingsFolderOnMac() {
        assertEquals( Path.of( "/h/.cocovila" ), on( "Mac OS X", Map.of() ).settingsFolder() );
    }

    @Test
    void settingsFolderOnLinux() {
        assertEquals( Path.of( "/h/.cocovila" ),
                on( "Linux", Map.of( "XDG_CONFIG_HOME", "/x" ) ).settingsFolder() );
    }

    @Test
    void settingsFolderOnWindows() {
        assertEquals( Path.of( "/appdata/CoCoViLa" ),
                on( "Windows 11", Map.of( "APPDATA", "/appdata" ) ).settingsFolder() );
    }

    @Test
    void settingsFolderOnWindowsWithoutAppData() {
        assertEquals( Path.of( "/h/AppData/Roaming/CoCoViLa" ),
                on( "Windows 11", Map.of( "APPDATA", " " ) ).settingsFolder() );
        assertEquals( Path.of( "/h/AppData/Roaming/CoCoViLa" ),
                on( "Windows 11", Map.of() ).settingsFolder() );
    }

    @Test
    void settingsFileIsInTheSettingsFolder() {
        assertEquals( Path.of( "/h/.cocovila/config.xml" ), on( "Linux", Map.of() ).settingsFile() );
    }

    @Test
    void workFolderIsInHome() {
        assertEquals( Path.of( "/h/CoCoViLa" ), on( "Windows 11", Map.of() ).workFolder() );
        assertEquals( Path.of( "/h/CoCoViLa" ), on( "Linux", Map.of() ).workFolder() );
    }

    @Test
    void relativeGeneratedFolderIsInTheWorkFolder() {
        assertEquals( Path.of( "/h/CoCoViLa/generated" ),
                on( "Linux", Map.of() ).generatedFolder( "generated" ) );
        assertEquals( Path.of( "/h/CoCoViLa/out/gen" ),
                on( "Linux", Map.of() ).generatedFolder( "out/gen" ) );
    }

    @Test
    void absoluteGeneratedFolderIsKept() {
        assertEquals( Path.of( "/tmp/g" ), on( "Linux", Map.of() ).generatedFolder( "/tmp/g" ) );
    }

    @Test
    void blankGeneratedFolderIsTheDefault() {
        UserFolders folders = on( "Linux", Map.of() );
        Path generated = Path.of( "/h/CoCoViLa/generated" );
        assertEquals( generated, folders.generatedFolder( null ) );
        assertEquals( generated, folders.generatedFolder( "" ) );
        assertEquals( generated, folders.generatedFolder( "  " ) );
    }

    @Test
    void invalidGeneratedFolderIsTheDefault() {
        // NUL is invalid everywhere; on Windows also quotes, <>|?* and more
        assertEquals( Path.of( "/h/CoCoViLa/generated" ),
                on( "Linux", Map.of() ).generatedFolder( "gen\0erated" ) );
    }

    @Test
    void generatedFolderIsStripped() {
        assertEquals( Path.of( "/tmp/g" ), on( "Linux", Map.of() ).generatedFolder( " /tmp/g " ) );
    }

    @Test
    void theDefaultGeneratedFolderIsStoredBlank() {
        UserFolders folders = on( "Linux", Map.of() );
        assertEquals( "", folders.generatedSetting( "/h/CoCoViLa/generated" ) );
        assertEquals( "", folders.generatedSetting( "generated" ) );
        assertEquals( "", folders.generatedSetting( null ) );
        assertEquals( "", folders.generatedSetting( "gen\0erated" ) );
    }

    @Test
    void otherGeneratedFoldersAreStoredAsGiven() {
        UserFolders folders = on( "Linux", Map.of() );
        assertEquals( "out", folders.generatedSetting( "out" ) );
        assertEquals( "/tmp/g", folders.generatedSetting( " /tmp/g " ) );
    }

    // The import, in a temporary home and start folder.

    private Path home() {
        return temp.resolve( "home" );
    }

    private Path start() {
        return temp.resolve( "start" );
    }

    private UserFolders inTemp() throws IOException {
        Files.createDirectories( home() );
        Files.createDirectories( start() );
        return new UserFolders( "Linux", Map.of(), home(), start() );
    }

    private static Path write( Path file, String content ) throws IOException {
        Files.createDirectories( file.getParent() );
        return Files.writeString( file, content );
    }

    @Test
    void existingSettingsAreRead() throws IOException {
        UserFolders folders = inTemp();
        write( folders.settingsFile(), "new" );
        write( start().resolve( "config.xml" ), "start" );
        write( folders.workFolder().resolve( "config.xml" ), "web start" );

        assertEquals( folders.settingsFile(), folders.settingsToRead() );
        assertEquals( "new", Files.readString( folders.settingsFile() ) );
    }

    @Test
    void importsFromTheStartFolderFirst() throws IOException {
        UserFolders folders = inTemp();
        write( start().resolve( "config.xml" ), "start" );
        write( folders.workFolder().resolve( "config.xml" ), "web start" );

        assertEquals( folders.settingsFile(), folders.settingsToRead() );
        assertEquals( "start", Files.readString( folders.settingsFile() ) );
    }

    @Test
    void importsFromTheWorkFolder() throws IOException {
        UserFolders folders = inTemp();
        write( folders.workFolder().resolve( "config.xml" ), "web start" );

        assertEquals( folders.settingsFile(), folders.settingsToRead() );
        assertEquals( "web start", Files.readString( folders.settingsFile() ) );
    }

    @Test
    void aFolderNamedLikeTheOldFileIsNotImported() throws IOException {
        UserFolders folders = inTemp();
        Files.createDirectories( start().resolve( "config.xml" ) );
        write( folders.workFolder().resolve( "config.xml" ), "web start" );

        folders.settingsToRead();
        assertEquals( "web start", Files.readString( folders.settingsFile() ) );
    }

    @Test
    void oldFileIsLeftAlone() throws IOException {
        UserFolders folders = inTemp();
        Path old = write( start().resolve( "config.xml" ), "start" );
        FileTime modified = FileTime.fromMillis( 1_000_000_000_000L );
        Files.setLastModifiedTime( old, modified );

        folders.settingsToRead();
        assertEquals( "start", Files.readString( old ) );
        assertEquals( modified, Files.getLastModifiedTime( old ) );
    }

    @Test
    void withoutOldSettingsTheNewFileIsReturned() throws IOException {
        UserFolders folders = inTemp();

        assertEquals( folders.settingsFile(), folders.settingsToRead() );
        assertFalse( Files.exists( folders.settingsFile() ) );
    }

    @Test
    void importDoesNotOverwriteASettingsFileThatAppeared() throws IOException {
        // another instance imported or saved between the check and the copy
        UserFolders folders = inTemp();
        Path old = write( start().resolve( "config.xml" ), "start" );
        write( folders.settingsFile(), "other instance" );

        assertEquals( folders.settingsFile(), folders.importSettings( old ) );
        assertEquals( "other instance", Files.readString( folders.settingsFile() ) );
    }

    @Test
    void importFailureReadsTheOldFile() throws IOException {
        UserFolders folders = inTemp();
        Path old = write( start().resolve( "config.xml" ), "start" );
        write( folders.settingsFolder(), "a file where the folder should be" );

        assertEquals( old, folders.settingsToRead() );
    }
}
