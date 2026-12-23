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
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ee.ioc.cs.vsle.editor.Session.State;
import ee.ioc.cs.vsle.editor.Session.Tab;

class SessionTest {

    @TempDir
    Path temp;

    private Path folder;
    private Session session;

    @BeforeEach
    void open() {
        folder = temp.resolve( "settings" );
        session = Session.open( folder ).orElseThrow();
    }

    @AfterEach
    void close() {
        session.close();
    }

    private Session reopen() {
        session.close();
        session = Session.open( folder ).orElseThrow();
        return session;
    }

    private static Tab tab( String scheme, Path unsaved ) {
        return new Tab( "/p/Dif/Dif.xml", scheme, unsaved, 1f, true, false, true, false );
    }

    @Test
    void theFirstStartHasNoSession() {
        assertEquals( Optional.empty(), session.load() );
    }

    @Test
    void theTabsComeBackAsTheyWere() throws IOException {
        State state = new State( List.of(
                new Tab( "/p/Dif/Dif.xml", "/p/Dif/ex 2;õ.syn", null, 0.75f, true, false, false, true ),
                new Tab( "/p/calc.xml", null, session.writeUnsaved( "calc", new byte[] { 1 } ), 2f, false, true, true, false ) ), 1 );
        session.save( state );

        assertEquals( Optional.of( state ), reopen().load() );
    }

    @Test
    void closingEveryTabIsRememberedToo() throws IOException {
        session.save( new State( List.of(), -1 ) );
        assertEquals( Optional.of( new State( List.of(), -1 ) ), reopen().load() );
    }

    @Test
    void anUnsavedSchemeIsKeptUntilTheNextSessionIsSaved() throws IOException {
        Path first = session.writeUnsaved( "ex2", new byte[] { 1, 2 } );
        session.save( new State( List.of( tab( null, first ) ), 0 ) );

        reopen().load();
        assertArrayEquals( new byte[] { 1, 2 }, Files.readAllBytes( first ) );

        Path second = session.writeUnsaved( "ex2", new byte[] { 3 } );
        session.save( new State( List.of( tab( null, second ) ), 0 ) );
        assertFalse( Files.exists( first ) );
        assertArrayEquals( new byte[] { 3 }, Files.readAllBytes( second ) );
    }

    @Test
    void anUnsavedSchemeThatCouldNotBeOpenedStays() throws IOException {
        Path copy = session.writeUnsaved( "ex2", new byte[] { 1 } );
        session.save( new State( List.of( tab( null, copy ) ), 0 ) );

        reopen().load();
        session.keep( copy );
        session.save( new State( List.of(), -1 ) );
        assertTrue( Files.exists( copy ) );
    }

    @Test
    void whenSavingFailsTheEarlierSessionAndItsCopiesStay() throws IOException {
        Path copy = session.writeUnsaved( "ex2", new byte[] { 1 } );
        State state = new State( List.of( tab( null, copy ) ), 0 );
        session.save( state );

        Files.createDirectories( folder.resolve( "session.xml.part" ) );
        assertThrows( IOException.class, () -> session.save( new State( List.of(), -1 ) ) );

        assertTrue( Files.exists( copy ) );
        assertEquals( Optional.of( state ), reopen().load() );
    }

    @Test
    void aBrokenSessionFileIsNoSessionAndTheCopiesStay() throws IOException {
        Path copy = session.writeUnsaved( "ex2", new byte[] { 1 } );
        session.save( new State( List.of( tab( null, copy ) ), 0 ) );
        Files.writeString( folder.resolve( Session.FILE_NAME ), "<properties>" );

        assertEquals( Optional.empty(), reopen().load() );
        session.save( new State( List.of(), -1 ) );
        assertTrue( Files.exists( copy ) );
    }

    @Test
    void aCopyIsOnlyLookedForInItsFolder() throws IOException {
        session.save( new State( List.of( tab( null, temp.resolve( "ex2.syn" ) ) ), 0 ) );
        Path file = folder.resolve( Session.FILE_NAME );
        Files.writeString( file, Files.readString( file ).replace( ">ex2.syn<", ">../../ex2.syn<" ) );

        assertEquals( folder.resolve( Session.UNSAVED_FOLDER ).resolve( "ex2.syn" ),
                reopen().load().orElseThrow().tabs().get( 0 ).unsaved() );
    }

    @Test
    void aZoomThatShowsNothingIsNotUsed() throws IOException {
        for ( float zoom : new float[] { 0f, -1f, Float.NaN, Float.POSITIVE_INFINITY } ) {
            session.save( new State( List.of( new Tab( "/p/p.xml", null, null, zoom, true, true, true, true ) ), 0 ) );
            assertEquals( 1f, session.load().orElseThrow().tabs().get( 0 ).zoom() );
        }
    }

    @Test
    void anyTitleMakesAFileName() throws IOException {
        Path copy = session.writeUnsaved( "../a/b:c*" + "x".repeat( 300 ), new byte[0] );
        assertEquals( folder.resolve( Session.UNSAVED_FOLDER ), copy.getParent() );
        session.writeUnsaved( "", new byte[0] );
    }

    @Test
    void onlyOneEditorHasTheSession() {
        assertEquals( Optional.empty(), Session.open( folder ) );
        session.close();
        session = Session.open( folder ).orElseThrow();
    }
}
