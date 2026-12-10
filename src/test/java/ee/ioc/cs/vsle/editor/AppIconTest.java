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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class AppIconTest {

    private static List<Integer> widths( List<Image> images ) {
        List<Integer> widths = new ArrayList<>();
        for ( Image image : images ) {
            assertEquals( image.getWidth( null ), image.getHeight( null ), "square" );
            widths.add( image.getWidth( null ) );
        }
        return widths;
    }

    @Test
    void windowIconsComeInEverySize() {
        assertEquals( List.of( 16, 24, 32, 48, 64, 128, 256 ), widths( AppIcon.windowImages() ) );
    }

    @Test
    void theMacIconIsLarge() {
        Image image = AppIcon.macImage();
        assertEquals( 512, image.getWidth( null ) );
        assertEquals( 512, image.getHeight( null ) );
    }

    // These need a display, so they are skipped in headless builds.

    private static JFrame open( JFrame frame ) throws Exception {
        SwingUtilities.invokeAndWait( () -> {
            frame.setSize( 200, 100 );
            frame.setVisible( true );
        } );
        SwingUtilities.invokeAndWait( () -> { } ); // deliver WINDOW_OPENED
        return frame;
    }

    @Test
    void openedWindowsGetTheIcon() throws Exception {
        assumeFalse( GraphicsEnvironment.isHeadless(), "needs a display" );
        AppIcon.install();

        JFrame frame = open( new JFrame() );
        try {
            assertEquals( List.of( 16, 24, 32, 48, 64, 128, 256 ), widths( frame.getIconImages() ) );
        } finally {
            SwingUtilities.invokeAndWait( frame::dispose );
        }
    }

    @Test
    void aWindowWithItsOwnIconKeepsIt() throws Exception {
        assumeFalse( GraphicsEnvironment.isHeadless(), "needs a display" );
        AppIcon.install();

        Image own = new BufferedImage( 16, 16, BufferedImage.TYPE_INT_ARGB );
        JFrame frame = new JFrame();
        frame.setIconImage( own );
        open( frame );
        try {
            assertEquals( 1, frame.getIconImages().size() );
            assertSame( own, frame.getIconImages().get( 0 ) );
        } finally {
            SwingUtilities.invokeAndWait( frame::dispose );
        }
    }
}
