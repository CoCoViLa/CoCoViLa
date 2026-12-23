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


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import ee.ioc.cs.vsle.editor.Updates.Version;

@Timeout( 30 )
class UpdatesTest {

    private static final Version V1 = new Version( 1, 0, 0 );
    private static final String DEB = "CoCoViLa-1.2.0-linux-x64.deb";

    @Test
    void versionsAreComparedByNumber() {
        Version nine = Version.parse( "1.9.0" ).orElseThrow();
        Version ten = Version.parse( "1.10.0" ).orElseThrow();
        assertTrue( ten.compareTo( nine ) > 0 );
        assertTrue( new Version( 2, 0, 0 ).compareTo( ten ) > 0 );
        assertEquals( "1.10.0", ten.toString() );
    }

    @Test
    void anythingButThreeNumbersIsNotAVersion() {
        for ( String text : new String[] { null, "", "0.9.8.12", "1.0", "v1.0.0", "1.0.0-rc1", "99999999999.0.0" } ) {
            assertEquals( Optional.empty(), Version.parse( text ), text );
        }
    }

    @Test
    void theLatestReleaseIsFound() throws Exception {
        try ( FakeReleases releases = new FakeReleases( "1.2.0" ) ) {
            assertEquals( Optional.of( new Version( 1, 2, 0 ) ), Updates.latest( releases.uri ) );
        }
        try ( FakeReleases releases = new FakeReleases( "0.9.8.12" ) ) {
            assertEquals( Optional.empty(), Updates.latest( releases.uri ) );
        }
    }

    @Test
    void anOnlyNewerVersionIsNews() {
        assertTrue( UpdateDialog.isNews( Optional.of( new Version( 1, 0, 1 ) ), V1, null ) );
        assertTrue( UpdateDialog.isNews( Optional.of( new Version( 1, 0, 2 ) ), V1, "1.0.1" ) );
        assertFalse( UpdateDialog.isNews( Optional.of( new Version( 1, 0, 1 ) ), V1, "1.0.1" ) );
        assertFalse( UpdateDialog.isNews( Optional.of( V1 ), V1, null ) );
        assertFalse( UpdateDialog.isNews( Optional.of( V1 ), new Version( 1, 1, 0 ), null ) );
        assertFalse( UpdateDialog.isNews( Optional.empty(), V1, null ) );
    }

    @Test
    void itLooksOnceADay() {
        Instant now = Instant.parse( "2026-12-23T12:00:00Z" );
        assertTrue( Updates.isDue( null, now ) );
        assertFalse( Updates.isDue( now.minus( Duration.ofHours( 23 ) ), now ) );
        assertTrue( Updates.isDue( now.minus( Duration.ofHours( 24 ) ), now ) );
        assertTrue( Updates.isDue( now.plus( Duration.ofDays( 9 ) ), now ) );
    }

    @Test
    void theInstallerIsTheOneForTheSystem() {
        assertEquals( Optional.of( "CoCoViLa-1.0.0-macos-arm64.dmg" ), Updates.installerName( V1, "Mac OS X", "aarch64" ) );
        assertEquals( Optional.of( "CoCoViLa-1.0.0-macos-x64.dmg" ), Updates.installerName( V1, "Mac OS X", "x86_64" ) );
        assertEquals( Optional.of( "CoCoViLa-1.0.0-windows-x64.msi" ), Updates.installerName( V1, "Windows 11", "amd64" ) );
        assertEquals( Optional.of( "CoCoViLa-1.0.0-linux-x64.deb" ), Updates.installerName( V1, "Linux", "amd64" ) );
        assertEquals( Optional.empty(), Updates.installerName( V1, "Linux", "aarch64" ) );
        assertEquals( Optional.empty(), Updates.installerName( V1, "Windows 11", "aarch64" ) );
        assertEquals( Optional.empty(), Updates.installerName( V1, "FreeBSD", "amd64" ) );
    }

    @Test
    void theInstallerIsDownloaded() throws Exception {
        byte[] content = new byte[300_000];
        content[ 7 ] = 1;
        List<Integer> percents = new ArrayList<>();
        try ( FakeReleases releases = new FakeReleases( "1.2.0" ) ) {
            releases.addInstaller( "1.2.0", DEB, content, content );
            Path file = Updates.download( releases.uri, new Version( 1, 2, 0 ), DEB, percents::add );
            assertEquals( DEB, file.getFileName().toString() );
            assertArrayEquals( content, Files.readAllBytes( file ) );
            assertEquals( 100, percents.get( percents.size() - 1 ) );
            Files.delete( file );
            Files.delete( file.getParent() );
        }
    }

    @Test
    void anotherFileThanTheReleasedOneIsRefused() throws Exception {
        try ( FakeReleases releases = new FakeReleases( "1.2.0" ) ) {
            releases.addInstaller( "1.2.0", DEB, new byte[] { 1 }, new byte[] { 2 } );
            long before = downloads();
            assertThrows( IOException.class,
                    () -> Updates.download( releases.uri, new Version( 1, 2, 0 ), DEB, percent -> { } ) );
            assertEquals( before, downloads() );
        }
    }

    @Test
    void aReleaseWithoutTheInstallerIsAnError() throws Exception {
        try ( FakeReleases releases = new FakeReleases( "1.2.0" ) ) {
            Version version = new Version( 1, 2, 0 );
            assertThrows( IOException.class, () -> Updates.download( releases.uri, version, DEB, percent -> { } ) );
            releases.addInstaller( "1.2.0", "another.deb", new byte[1], new byte[1] );
            IOException e = assertThrows( IOException.class,
                    () -> Updates.download( releases.uri, version, DEB, percent -> { } ) );
            assertTrue( e.getMessage().contains( DEB ), e.getMessage() );
        }
    }

    @Test
    void onlyLinuxInstallsFromATerminal() {
        assertEquals( Optional.of( List.of( "msiexec", "/i", "a b.msi" ) ), Updates.openCommand( Path.of( "a b.msi" ) ) );
        assertEquals( Optional.of( List.of( "open", "a.dmg" ) ), Updates.openCommand( Path.of( "a.dmg" ) ) );
        assertEquals( Optional.empty(), Updates.openCommand( Path.of( "a.deb" ) ) );
    }

    private static long downloads() throws IOException {
        try ( var files = Files.list( Path.of( System.getProperty( "java.io.tmpdir" ) ) ) ) {
            return files.filter( file -> file.getFileName().toString().startsWith( "cocovila-update" ) ).count();
        }
    }
}
