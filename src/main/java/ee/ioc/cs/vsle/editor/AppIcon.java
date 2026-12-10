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

import java.awt.AWTEvent;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Taskbar;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.commons.lang3.SystemUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The CoCoViLa icon, drawn in {@code src/main/icons/cocovila.svg} and
 * rendered into {@code images/icon} by {@code src/main/icons/render.sh}.
 */
public final class AppIcon {

    private static final Logger logger = LoggerFactory.getLogger( AppIcon.class );

    private static final int[] SIZES = { 16, 24, 32, 48, 64, 128, 256 };

    private static List<Image> windowImages;
    private static boolean installed;

    private AppIcon() {
    }

    /**
     * @return the window icon in every size, smallest first
     */
    static synchronized List<Image> windowImages() {
        if ( windowImages == null ) {
            List<Image> images = new ArrayList<>();
            for ( int size : SIZES ) {
                Image image = load( "cocovila-" + size + ".png" );
                if ( image != null ) {
                    images.add( image );
                }
            }
            windowImages = List.copyOf( images );
        }
        return windowImages;
    }

    /**
     * @return the Dock icon for macOS, drawn on the macOS icon grid; null if
     *         it is missing
     */
    static Image macImage() {
        return load( "cocovila-macos.png" );
    }

    private static Image load( String name ) {
        URL url = AppIcon.class.getResource( "/images/icon/" + name );
        if ( url == null ) {
            logger.warn( "Icon {} is missing", name );
            return null;
        }
        try {
            return ImageIO.read( url );
        } catch ( IOException e ) {
            logger.warn( "Cannot read icon " + name, e );
            return null;
        }
    }

    /**
     * Makes the CoCoViLa icon the application's icon, in the Dock on macOS,
     * and the icon of every window that opens without one of its own. Call it
     * once, before the first window opens; later calls do nothing.
     */
    public static synchronized void install() {
        if ( installed || GraphicsEnvironment.isHeadless() ) {
            return;
        }
        installed = true;

        List<Image> images = windowImages();
        if ( images.isEmpty() ) {
            return;
        }

        if ( Taskbar.isTaskbarSupported() ) {
            Taskbar taskbar = Taskbar.getTaskbar();
            if ( taskbar.isSupported( Taskbar.Feature.ICON_IMAGE ) ) {
                Image image = SystemUtils.IS_OS_MAC ? macImage() : images.get( images.size() - 1 );
                if ( image != null ) {
                    taskbar.setIconImage( image );
                }
            }
        }

        Toolkit.getDefaultToolkit().addAWTEventListener( event -> {
            if ( event.getID() == WindowEvent.WINDOW_OPENED ) {
                Window window = ( (WindowEvent) event ).getWindow();
                if ( window.getIconImages().isEmpty() ) {
                    window.setIconImages( images );
                }
            }
        }, AWTEvent.WINDOW_EVENT_MASK );
    }
}
