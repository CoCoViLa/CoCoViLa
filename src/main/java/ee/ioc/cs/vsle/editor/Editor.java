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

import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.swing.*;
import javax.swing.event.*;
import javax.swing.undo.*;

import ee.ioc.cs.vsle.util.SystemUtils;
import org.apache.commons.lang3.*;
import org.slf4j.*;

import ee.ioc.cs.vsle.editor.EditorActionListener.CloneAction;
import ee.ioc.cs.vsle.editor.EditorActionListener.DeleteAction;
import ee.ioc.cs.vsle.editor.EditorActionListener.RedoAction;
import ee.ioc.cs.vsle.editor.EditorActionListener.UndoAction;
import ee.ioc.cs.vsle.editor.scheme.*;
import ee.ioc.cs.vsle.packageparse.*;
import ee.ioc.cs.vsle.synthesize.*;
import ee.ioc.cs.vsle.util.*;
import ee.ioc.cs.vsle.vclass.*;

/**
 * <a href="http://vsledit.sourceforge.net">Visual Specification Language Editor</a>
 * main module for combining separate logical units (Built in the IconEditor)
 * into a structured schema.
 * 
 * @author Ando Saabas, Aulo Aasma
 * @version 1.0
 */
public class Editor extends JFrame implements ChangeListener {

    private static final long serialVersionUID = 1L;

    private static final Logger logger = LoggerFactory.getLogger( Editor.class );
    
    private static Editor s_instance;

    DnDTabbedPane tabbedPane;

    private EditorActionListener aListener;
    DeleteAction deleteAction;
    UndoAction undoAction;
    RedoAction redoAction;
    CloneAction cloneAction;

    JMenuBar menuBar;

    public static final String WINDOW_TITLE = "CoCoViLa - Scheme Editor";

    private JCheckBoxMenuItem gridCheckBox;
    private JCheckBoxMenuItem ctrlCheckBox;
    private JCheckBoxMenuItem showPortCheckBox;
    private JCheckBoxMenuItem showObjectNamesCheckBox;

    /** Keeps the open tabs; null if they are not kept, e.g. as another
     *  running editor does it. */
    private Session session;
    private final AtomicBoolean stateSaved = new AtomicBoolean();
    
    /**
     * Class constructor [1].
     */
    private Editor() {
        initialize();
        validate();
    } // Editor

    /**
     * Application initializer.
     */
    private void initialize() {
        setLocationByPlatform( true );
        setDefaultCloseOperation( JFrame.EXIT_ON_CLOSE );
        addComponentListener( new ComponentResizer( ComponentResizer.CARE_FOR_MINIMUM ) );
        tabbedPane = new DnDTabbedPane();
        tabbedPane.setTabLayoutPolicy( JTabbedPane.SCROLL_TAB_LAYOUT );
        tabbedPane.addChangeListener( this );
        undoAction = new UndoAction();
        redoAction = new RedoAction();
        deleteAction = new DeleteAction();
        cloneAction = new CloneAction();
        makeMenu();
        getContentPane().add(tabbedPane);
        initActions();
    } // initialize

    /**
     * Creates Action objects and initializes Input and Action mappings
     */
    private void initActions() {
        JRootPane rp = getRootPane();

        ActionMap am = rp.getActionMap();
        InputMap im = rp.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        
        am.put(DeleteAction.class, deleteAction);
        am.put(CloneAction.class, cloneAction);

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0),
                DeleteAction.class );
        im.put(Shortcuts.PLATFORM.menu(KeyEvent.VK_D), CloneAction.class);
    }

    /**
     * Build menu.
     */
    public void makeMenu() {
        JMenuItem menuItem;

        JMenu menu;
        JMenu submenu;

        menuBar = new JMenuBar();
        setJMenuBar( menuBar );
        menu = new JMenu( Menu.MENU_FILE );
        menu.setMnemonic( KeyEvent.VK_F );
        menuItem = new JMenuItem( Menu.NEW_SCHEME, KeyEvent.VK_N );
        menuItem.addActionListener( getActionListener() );
        menuItem.setAccelerator( Shortcuts.PLATFORM.menu( KeyEvent.VK_N ) );
        menu.add( menuItem );
        menu.addSeparator();
        menuItem = new JMenuItem( Menu.LOAD_SCHEME, KeyEvent.VK_O );
        menuItem.addActionListener( getActionListener() );
        menuItem.setAccelerator( Shortcuts.PLATFORM.open );
        menu.add( menuItem );
        menuItem = new JMenuItem( Menu.RELOAD_SCHEME, KeyEvent.VK_R );
        menuItem.addActionListener( getActionListener() );
        menuItem.setAccelerator( Shortcuts.PLATFORM.menu( KeyEvent.VK_R ) );
        menu.add( menuItem );
        menu.addSeparator();
        menuItem = new JMenuItem( Menu.SAVE_SCHEME, KeyEvent.VK_S );
        menuItem.addActionListener( getActionListener() );
        menuItem.setAccelerator( Shortcuts.PLATFORM.save );
        menu.add( menuItem );
        menuItem = new JMenuItem( Menu.SAVE_SCHEME_AS );
        menuItem.addActionListener( getActionListener() );
        menuItem.setAccelerator( Shortcuts.PLATFORM.menu( KeyEvent.VK_S, InputEvent.SHIFT_DOWN_MASK ) );
        menu.add( menuItem );
        menu.addSeparator();
        menuItem = new JMenuItem( Menu.DELETE_SCHEME, KeyEvent.VK_D );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        
        submenu = new JMenu( Menu.EXPORT_MENU );
        menu.add(submenu);
        //submenu.setMnemonic( KeyEvent.VK_E );
        
        SchemeExporter.makeSchemeExportMenu(submenu, getActionListener());
        
        // Export window graphics
        submenu.add(GraphicsExporter.getExportMenu());

        menu.addSeparator();
        menuItem = new JMenuItem( Menu.PRINT, KeyEvent.VK_P );
        menuItem.addActionListener( getActionListener() );
        menuItem.setAccelerator( Shortcuts.PLATFORM.menu( KeyEvent.VK_P ) );
        menu.add( menuItem );
        menu.addSeparator();
        menuItem = new JMenuItem( Menu.EXIT, KeyEvent.VK_X );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        menuBar.add( menu );
        menu = new JMenu( Menu.MENU_EDIT );
        menu.setMnemonic( KeyEvent.VK_E );

        menu.add( undoAction );
        menu.add( redoAction );
        menu.add(cloneAction);

        menuItem = new JMenuItem(Menu.SCHEME_FIND, KeyEvent.VK_F);
        menuItem.addActionListener(getActionListener());
        menuItem.setAccelerator(Shortcuts.PLATFORM.find);
        menu.add(menuItem);

        menuItem = new JMenuItem( Menu.SELECT_ALL, KeyEvent.VK_A );
        menuItem.addActionListener( getActionListener() );
        menuItem.setAccelerator( Shortcuts.PLATFORM.menu( KeyEvent.VK_A ) );
        menu.add( menuItem );
        menuItem = new JMenuItem( Menu.CLEAR_ALL, KeyEvent.VK_C );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );

        final JCheckBoxMenuItem painterEnabled = new JCheckBoxMenuItem( Menu.CLASSPAINTER, true );
        painterEnabled.addActionListener( getActionListener() );
        menu.add( painterEnabled );

        menu.getPopupMenu().addPopupMenuListener( new PopupMenuListener() {

            @Override
            public void popupMenuCanceled( PopupMenuEvent e ) {
                // ignore
            }

            @Override
            public void popupMenuWillBecomeInvisible( PopupMenuEvent e ) {
                // ignore
            }

            @Override
            public void popupMenuWillBecomeVisible( PopupMenuEvent e ) {
                Canvas canvas = Editor.getInstance().getCurrentCanvas();
                if ( canvas == null || !canvas.getPackage().hasPainters() ) {
                    painterEnabled.setVisible( false );
                } else {
                    painterEnabled.setVisible( true );
                    painterEnabled.setSelected( canvas.isEnableClassPainter() );
                }
            }

        } );

        menuBar.add( menu );
        
        menu = new JMenu( Menu.MENU_VIEW );
        menu.setMnemonic( KeyEvent.VK_V );
        gridCheckBox = new JCheckBoxMenuItem( Menu.GRID, RuntimeProperties.isShowGrid() );
        gridCheckBox.setMnemonic( 'G' );
        gridCheckBox.addActionListener( getActionListener() );
        menu.add( gridCheckBox );
        
        ctrlCheckBox = new JCheckBoxMenuItem( Menu.CONTROL_PANEL, RuntimeProperties.isShowControls() );
        ctrlCheckBox.setMnemonic( 'C' );
        ctrlCheckBox.addActionListener( getActionListener() );
        menu.add( ctrlCheckBox );
        
        showPortCheckBox = new JCheckBoxMenuItem( Menu.SHOW_PORTS, true );
        showPortCheckBox.addActionListener( getActionListener() );
        menu.add( showPortCheckBox );
        
        showObjectNamesCheckBox = new JCheckBoxMenuItem( Menu.SHOW_NAMES, false );
        showObjectNamesCheckBox.addActionListener( getActionListener() );
        menu.add( showObjectNamesCheckBox );
        
        //sync View with current canvas
        menu.getPopupMenu().addPopupMenuListener( new PopupMenuListener() {

            @Override
            public void popupMenuWillBecomeVisible( PopupMenuEvent e ) {
                Canvas canvas;
                
                if( ( canvas = getCurrentCanvas() ) == null ) 
                    return;
                
                gridCheckBox.setSelected( canvas.isGridVisible() );
                ctrlCheckBox.setSelected( canvas.isCtrlPanelVisible() );
                showPortCheckBox.setSelected( canvas.isDrawPorts() );
                showObjectNamesCheckBox.setSelected( canvas.isShowObjectNames() );
            }

            @Override
            public void popupMenuWillBecomeInvisible( PopupMenuEvent e ) {
                // ignore
            }

            @Override
            public void popupMenuCanceled( PopupMenuEvent e ) {
                // ignore
            }

        } );
        
        menuBar.add( menu );
        
        menu = new JMenu( Menu.MENU_PACKAGE );
        menu.setMnemonic( KeyEvent.VK_P );
        menuItem = new JMenuItem( Menu.LOAD, KeyEvent.VK_L );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        menuItem = new JMenuItem( Menu.RELOAD, KeyEvent.VK_R );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        menuItem = new JMenuItem( Menu.INFO, KeyEvent.VK_I );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        if (Desktop.isDesktopSupported()) {
            menuItem = new JMenuItem(Menu.BROWSE_PACKAGE, KeyEvent.VK_B);
            menuItem.addActionListener(getActionListener());
            menu.add(menuItem);
        }
        menuItem = new JMenuItem( Menu.CLOSE, KeyEvent.VK_C );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        menuItem = new JMenuItem( Menu.CLOSE_ALL );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        menuBar.add( menu );
        menu.add( new JSeparator() );
        final JMenu submenuRecent = new JMenu( Menu.RECENT );
        submenuRecent.getPopupMenu().addPopupMenuListener( new PopupMenuListener() {

            final JMenuItem empty = new JMenuItem( "Empty" );

            @Override
            public void popupMenuWillBecomeVisible( PopupMenuEvent e ) {

                makeRecentSubMenu( submenuRecent );

                if ( submenuRecent.getMenuComponentCount() == 0 ) {

                    submenuRecent.add( empty );
                    empty.setEnabled( false );

                } else {
                    if ( ! ( ( submenuRecent.getMenuComponentCount() == 1 ) && ( submenuRecent.getPopupMenu().getComponentIndex(
                            empty ) >= -1 ) ) ) {
                        submenuRecent.remove( empty );
                    }
                }

            }

            @Override
            public void popupMenuWillBecomeInvisible( PopupMenuEvent e ) {
                // ignore
            }

            @Override
            public void popupMenuCanceled( PopupMenuEvent e ) {
                // ignore
            }

        } );
        menu.add( submenuRecent );
        final JMenu menuScheme = new JMenu( Menu.MENU_SCHEME );
        menuScheme.setMnemonic( KeyEvent.VK_S );
        makeSchemeMenu( menuScheme );

        menuScheme.getPopupMenu().addPopupMenuListener( new PopupMenuListener() {

            @Override
            public void popupMenuWillBecomeVisible( PopupMenuEvent e ) {

                makeSchemeMenu( menuScheme );

            }

            @Override
            public void popupMenuWillBecomeInvisible( PopupMenuEvent e ) {
                // ignore
            }

            @Override
            public void popupMenuCanceled( PopupMenuEvent e ) {
                // ignore
            }

        } );

        /*
         * menuItem = new JMenuItem("Planner");
         * menuItem.addActionListener(aListener); menuScheme.add(menuItem);
         * menuItem = new JMenuItem("Plan, compile, run");
         * menuItem.setActionCommand("Run");
         * menuItem.addActionListener(aListener); menuScheme.add(menuItem);
         */
        // menuScheme.setMnemonic(KeyEvent.VK_A);
        menuBar.add( menuScheme );
        menu = new JMenu( Menu.MENU_OPTIONS );
        menu.setMnemonic( KeyEvent.VK_O );

        menuItem = new JMenuItem( Menu.SETTINGS, KeyEvent.VK_S );
        menuItem.addActionListener( getActionListener() );
        menuItem.setAccelerator( Shortcuts.PLATFORM.menu( KeyEvent.VK_J ) );
        menu.add( menuItem );

        menuItem = new JMenuItem( Menu.FONTS );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        
        menuItem = new JMenuItem( Menu.SAVE_SETTINGS );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );

        submenu = new JMenu( Menu.MENU_LAF );
        submenu.setMnemonic( KeyEvent.VK_L );
        Look.getInstance().createMenuItems( submenu );
        menu.add( submenu );
        menuBar.add( menu );
        
        makeToolsMenu( menuBar );
        
        menu = new JMenu( Menu.MENU_HELP );
        menu.setMnemonic( KeyEvent.VK_H );
        menuBar.add( menu );
        menuItem = new JMenuItem( Menu.DOCS, KeyEvent.VK_D );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        menuItem = new JMenuItem( Menu.DEMO_PACKAGES, KeyEvent.VK_P );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        menuItem = new JMenuItem( Menu.UPDATES, KeyEvent.VK_U );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
    }

    /**
     * Display information dialog to application user.
     * 
     * @param title - information dialog title.
     * @param text - text displayed in the information dialog.
     */
    public void showInfoDialog( String title, String text ) {
        JOptionPane.showMessageDialog( this, text, title, JOptionPane.INFORMATION_MESSAGE );
    }

    /**
     * Overridden so we can exit when window is closed
     * 
     * @param e - Window Event.
     */
    @Override
    protected void processWindowEvent( WindowEvent e ) {
        // super.processWindowEvent(e); // automatic closing disabled,
        // confirmation asked instead.
        if ( e.getID() == WindowEvent.WINDOW_CLOSING ) {
            exitApplication();
        } else {
            super.processWindowEvent( e );
        }
    }

    /**
     * Makes Quit in the macOS application menu (Cmd+Q) and in the Dock exit
     * like File > Exit, which asks first and saves the settings. Without a
     * handler the application ends at once, and the settings are not saved.
     */
    private static void quitThroughExit( Editor window ) {
        if ( Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported( Desktop.Action.APP_QUIT_HANDLER ) ) {
            Desktop.getDesktop().setQuitHandler( ( event, response ) -> {
                response.cancelQuit();
                SwingUtilities.invokeLater( window::exitApplication );
            } );
        }
    }

    /**
     * Close application.
     */
    public void exitApplication() {
        int confirmed = JOptionPane.showConfirmDialog( this, exitQuestion(), Menu.EXIT, JOptionPane.OK_CANCEL_OPTION );
        switch ( confirmed ) {
        case JOptionPane.OK_OPTION:

            SwingUtilities.invokeLater( () -> saveAndExit( null ) );

            break;
        case JOptionPane.CANCEL_OPTION:
            break;
        }
    }

    /**
     * Quits, as File > Exit does, and opens the installer of a newer version.
     * It asks only when unsaved changes would be lost.
     */
    void quitAndInstall( Path installer ) {
        if ( session == null && getCanvases().stream().anyMatch( Editor::hasUnsavedChanges )
                && JOptionPane.showConfirmDialog( this, exitQuestion(), Menu.EXIT,
                        JOptionPane.OK_CANCEL_OPTION ) != JOptionPane.OK_OPTION ) {
            return;
        }
        saveAndExit( Updates.openCommand( installer ).orElseThrow() );
    }

    /**
     * @param command run just before exiting, or null; if it cannot be run,
     *            the application goes on
     */
    private void saveAndExit( List<String> command ) {
        try {
            saveSession();
        } catch ( IOException | RuntimeException e ) {
            logger.error( "Cannot keep the open tabs", e );
            if ( !exitWithoutSession( e ) ) {
                return;
            }
        }

        if ( command != null ) {
            try {
                new ProcessBuilder( command )
                        .redirectOutput( ProcessBuilder.Redirect.DISCARD )
                        .redirectError( ProcessBuilder.Redirect.DISCARD )
                        .start();
            } catch ( IOException e ) {
                logger.error( "Cannot run {}", command, e );
                JOptionPane.showMessageDialog( this, "The installer cannot be opened:\n" + e.getMessage(),
                        Menu.UPDATES, JOptionPane.ERROR_MESSAGE );
                return;
            }
        }

        int state = getExtendedState();

        if ( ( state & MAXIMIZED_BOTH ) == MAXIMIZED_BOTH ) {
            // need to remember window's size in normal mode...looks ugly,
            // any other ideas how to get normal size while staying maximized?
            setExtendedState( NORMAL );
        }

        RuntimeProperties.setSchemeEditorWindowProps( getBounds(), state );

        RuntimeProperties.save();

        stateSaved.set( true );
        System.exit( 0 );
    }

    /**
     * @return the question to ask before exiting, which tells what happens to
     *         unsaved changes
     */
    String exitQuestion() {
        String question = "Exit Application?";
        StringBuilder unsaved = new StringBuilder();
        for ( Canvas canvas : getCanvases() ) {
            if ( hasUnsavedChanges( canvas ) ) {
                unsaved.append( "\n    " ).append( titleOf( canvas ) );
            }
        }
        if ( unsaved.length() == 0 ) {
            return question;
        }
        return question + ( session != null
                ? "\n\nUnsaved changes are kept for the next start:"
                : "\n\nUnsaved changes will be lost:" ) + unsaved;
    }

    private boolean exitWithoutSession( Exception reason ) {
        return JOptionPane.showConfirmDialog( this,
                "The open tabs and unsaved changes cannot be kept:\n" + reason.getMessage()
                        + "\n\nExit anyway and lose unsaved changes?",
                Menu.EXIT, JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE ) == JOptionPane.OK_OPTION;
    }

    private static boolean hasUnsavedChanges( Canvas canvas ) {
        try {
            return canvas.hasUnsavedChanges();
        } catch ( RuntimeException e ) {
            logger.error( "Cannot compare the scheme with the saved one", e );
            return true;
        }
    }

    private static String titleOf( Canvas canvas ) {
        String scheme = canvas.getSchemeTitle();
        return scheme != null ? scheme : canvas.getPackage().getName();
    }

    /**
     * @return the tabs' canvases in order, then those in their own windows
     */
    private List<Canvas> getCanvases() {
        List<Canvas> canvases = new ArrayList<>();
        for ( int i = 0; i < tabbedPane.getTabCount(); i++ ) {
            canvases.add( (Canvas) tabbedPane.getComponentAt( i ) );
        }
        for ( Component canvas : tabbedPane.getDetached() ) {
            canvases.add( (Canvas) canvas );
        }
        return canvases;
    }

    /**
     * Saves which tabs are open, with their unsaved changes, for the next
     * start.
     */
    void saveSession() throws IOException {
        if ( session == null ) {
            return;
        }
        List<Session.Tab> tabs = new ArrayList<>();
        for ( Canvas canvas : getCanvases() ) {
            Path unsaved = canvas.hasUnsavedChanges()
                    ? session.writeUnsaved( titleOf( canvas ), canvas.getSchemeXml() )
                    : null;
            tabs.add( new Session.Tab( canvas.getPackage().getPath(), canvas.getLastScheme(), unsaved, canvas.getScale(),
                    canvas.isGridVisible(), canvas.isCtrlPanelVisible(), canvas.isDrawPorts(), canvas.isShowObjectNames() ) );
        }
        session.save( new Session.State( tabs, tabbedPane.getSelectedIndex() ) );
    }

    /**
     * Opens the tabs of the last session, and from now on keeps the open tabs
     * in the given one.
     *
     * @return the copies of unsaved schemes that could not be opened; they
     *         stay where they are
     */
    List<Path> restoreSession( Session lastSession, Session.State state ) {
        session = lastSession;
        List<Path> notOpened = new ArrayList<>();
        Canvas selected = null;
        for ( int i = 0; i < state.tabs().size(); i++ ) {
            Session.Tab tab = state.tabs().get( i );
            Canvas canvas = null;
            boolean unsavedOpened = false;
            try {
                File packageFile = new File( tab.packageFile() );
                canvas = packageFile.exists() ? openPackage( packageFile ) : null;
                if ( canvas != null ) {
                    canvas.setScale( tab.zoom() );
                    canvas.setGridVisible( tab.grid() );
                    canvas.setCtrlPanelVisible( tab.controls() );
                    canvas.setDrawPorts( tab.ports() );
                    canvas.showObjectNames( tab.names() );
                    unsavedOpened = openScheme( canvas, tab );
                    updateWindowTitle();
                }
            } catch ( RuntimeException e ) {
                logger.error( "Cannot open {} again", tab, e );
            }
            if ( tab.unsaved() != null && !unsavedOpened ) {
                session.keep( tab.unsaved() );
                notOpened.add( tab.unsaved() );
            }
            if ( i == state.selected() ) {
                selected = canvas;
            }
        }
        if ( selected != null ) {
            tabbedPane.setSelectedComponent( selected );
        }
        return notOpened;
    }

    /**
     * @return true if the tab's unsaved changes were opened
     */
    private static boolean openScheme( Canvas canvas, Session.Tab tab ) {
        if ( tab.unsaved() != null && canvas.restoreUnsaved( tab.unsaved().toFile(), tab.schemeFile() ) ) {
            return true;
        }
        if ( tab.schemeFile() != null ) {
            File file = new File( tab.schemeFile() );
            if ( file.exists() ) {
                canvas.loadScheme( file );
            } else {
                canvas.setStatusBarText( "The scheme is no longer there: " + file );
            }
        }
        return false;
    }

    /**
     * Saves the settings and the open tabs when the application is ended from
     * outside, e.g. by logging out or by Eclipse's Terminate.
     */
    private void saveOnShutdown() {
        Runtime.getRuntime().addShutdownHook( new Thread( () -> {
            if ( stateSaved.get() ) {
                return;
            }
            CountDownLatch done = new CountDownLatch( 1 );
            SwingUtilities.invokeLater( () -> {
                saveStateOnce();
                done.countDown();
            } );
            try {
                // the event thread does not answer if it is what is exiting
                if ( !done.await( 2, TimeUnit.SECONDS ) ) {
                    if ( !saveStateOnce() ) {
                        done.await( 5, TimeUnit.SECONDS );
                    }
                }
            } catch ( InterruptedException e ) {
                Thread.currentThread().interrupt();
            }
        }, "save-on-shutdown" ) );
    }

    /**
     * @return false if the state is saved, or being saved, already
     */
    private boolean saveStateOnce() {
        if ( !stateSaved.compareAndSet( false, true ) ) {
            return false;
        }
        try {
            saveSession();
        } catch ( IOException | RuntimeException e ) {
            logger.error( "Cannot keep the open tabs", e );
        }
        int state = getExtendedState();
        if ( ( state & MAXIMIZED_BOTH ) == 0 ) {
            RuntimeProperties.setSchemeEditorWindowProps( getBounds(), state );
        }
        RuntimeProperties.save();
        return true;
    }

    /**
     * @param menu
     */
    private void makeRecentSubMenu( JMenu menu ) {

        menu.removeAll();

        for ( final Map.Entry<String, String> entry : RuntimeProperties.getRecentPackages().entrySet() ) {

            JMenuItem menuItem = new JMenuItem( entry.getKey() );
            menuItem.setToolTipText( entry.getValue() );
            
            menuItem.addActionListener( new ActionListener() {
                @Override
                public void actionPerformed( ActionEvent e ) {
                    openNewCanvasWithPackage( new File( entry.getValue() ) );
                }
            } );
            menu.add( menuItem );
        }
    }

    /**
     * @param menu
     */
    private void makeSchemeMenu( JMenu menu ) {
        menu.removeAll();

        // Specification...
        JMenuItem menuItem = new JMenuItem( Menu.SPECIFICATION, KeyEvent.VK_S );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        //Extend
        menuItem = new JMenuItem( Menu.EXTEND_SPEC, KeyEvent.VK_E );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        menu.add( new JSeparator() );
        // Run
        menuItem = new JMenuItem( Menu.RUN, KeyEvent.VK_R );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );

        //Propagate
        menuItem = new JCheckBoxMenuItem( Menu.PROPAGATE_VALUES, RuntimeProperties.isPropagateValues() );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );

        //Compute goal
        menuItem = new JCheckBoxMenuItem( Menu.COMPUTE_GOAL, RuntimeProperties.isComputeGoal() );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        
        menu.add( new JSeparator() );

        // Values
        menuItem = new JMenuItem( Menu.SCHEME_VALUES, KeyEvent.VK_V );
        menuItem.addActionListener( getActionListener() );
        boolean enabled = getCurrentCanvas() != null && getCurrentCanvas().getLastProgramRunnerID() != 0;
        menuItem.setEnabled( enabled );
        if(!enabled)
            menuItem.setToolTipText( "Run the scheme first" );
        menu.add( menuItem );
        
        menu.add( new JSeparator() );

        // Options
        menuItem = new JMenuItem( Menu.SCHEMEOPTIONS, KeyEvent.VK_O );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
    }

    /**
     * 
     */
    private void makeToolsMenu( JMenuBar _menuBar ) {
        
        JMenu menu = new JMenu( Menu.MENU_TOOLS );
        menu.setMnemonic( KeyEvent.VK_T );
        _menuBar.add( menu );
        
        JMenuItem menuItem = new JMenuItem( Menu.CLASS_EDITOR, KeyEvent.VK_C );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );

        menuItem = new JMenuItem( Menu.EXPERT_TABLE );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );

        menuItem = new JCheckBoxMenuItem( Menu.SHOW_ALGORITHM, RuntimeProperties.isShowAlgorithm() );
        menuItem.setToolTipText( "If checked, after planning a window with the synthesized algorithm will be shown" );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        
        menuItem = new JMenuItem( Menu.VIEW_THREADS );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
        
        menuItem = new JMenuItem( Menu.JAVA_CONSOLE );
        menuItem.addActionListener( getActionListener() );
        menu.add( menuItem );
    }

    /**
     * Check if Operating System type is Windows.
     * 
     * @param osType - Operating System type.
     * @return boolean - Operating System belongs to the Windows family or not.
     */
    public static boolean isWin( String osType ) {
        if ( osType != null && osType.startsWith( "Windows" ) ) {
            return true;
        }
        return false;
    }

    public enum OS { WIN, MAC, UNIX };
    
    /**
     * Return operating system type. Uses isWin, isMac, isUnix methods for
     * deciding on Os type and returns always the internally defined Os Type
     * (WIN,MAC or UNIX).
     */
    public static OS getOsType() {
      String os = System.getProperty("os.name");
      if(os != null) {
        os = os.toLowerCase();
        if(os.startsWith("win"))
          return OS.WIN;
        else if(os.startsWith("mac"))
          return OS.MAC;
        else
          return OS.UNIX;
      }
      return null;
    }
    
    /**
     * Package loader.
     * 
     * @param f - package file to be loaded.
     */
    void openNewCanvasWithPackage( File f ) {

        if ( openPackage( f ) != null ) {
            RuntimeProperties.setLastPath( f.getAbsolutePath() );
        }
    } // loadPackage

    /**
     * Opens a package in a new tab.
     *
     * @return the tab's canvas, or null if the package cannot be loaded
     */
    private Canvas openPackage( File f ) {
        VPackage pkg = PackageXmlProcessor.load( f );
        if ( pkg == null ) {
            return null;
        }
        Canvas canvas = new Canvas( pkg, f.getParent() + File.separator );
        RuntimeProperties.addOpenPackage( pkg );
        addCanvas( canvas );
        updateWindowTitle();
        return canvas;
    }

    /**
     * Selects the tab with the package, or opens it in a new one.
     */
    private void showPackage( File f ) {
        for ( Canvas canvas : getCanvases() ) {
            if ( tabbedPane.indexOfComponent( canvas ) >= 0
                    && new File( canvas.getPackage().getPath() ).getAbsoluteFile().equals( f ) ) {
                tabbedPane.setSelectedComponent( canvas );
                return;
            }
        }
        openNewCanvasWithPackage( f );
    }

    /**
     * Opens a package or scheme file given at the start, or from the file
     * manager.
     */
    private void openFile( File file ) {
        if ( !SchemeFile.isScheme( file ) ) {
            showPackage( file );
            return;
        }
        try {
            showScheme( file );
        } catch ( IOException e ) {
            logger.warn( "Cannot open {}", file, e );
            JOptionPane.showMessageDialog( this, "Cannot open " + file + "\n" + e.getMessage(), "Open Scheme",
                    JOptionPane.ERROR_MESSAGE );
        }
    }

    /**
     * Selects the scheme's tab, or opens the scheme in a new one with the
     * package that is beside it, or else with an open package of that name.
     *
     * @throws IOException if the file is not a scheme or has no package
     */
    void showScheme( File scheme ) throws IOException {
        for ( Canvas canvas : getCanvases() ) {
            if ( tabbedPane.indexOfComponent( canvas ) >= 0 && scheme.getAbsolutePath().equals( canvas.getLastScheme() ) ) {
                tabbedPane.setSelectedComponent( canvas );
                return;
            }
        }

        String name = SchemeFile.packageName( scheme );
        File packageFile = SchemeFile.packageBeside( scheme, name )
                .or( () -> getCanvases().stream()
                        .map( Canvas::getPackage )
                        .filter( pkg -> name.equals( pkg.getName() ) )
                        .map( pkg -> new File( pkg.getPath() ) )
                        .findFirst() )
                .orElseThrow( () -> new IOException( "Its package \"" + name + "\" is not in the same folder.\n"
                        + "Open the package first, then the scheme." ) );

        Canvas canvas = openPackage( packageFile );
        if ( canvas != null ) {
            RuntimeProperties.setLastPath( scheme.getAbsolutePath() );
            canvas.loadScheme( scheme );
            updateWindowTitle();
        }
    }

    /**
     * On macOS a double-clicked file comes as an event, also when it starts
     * the application. Elsewhere it is an argument.
     */
    private static void openFilesFromFinder( Editor window ) {
        if ( Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported( Desktop.Action.APP_OPEN_FILE ) ) {
            // called on the event thread
            Desktop.getDesktop().setOpenFileHandler( event -> {
                event.getFiles().forEach( window::openFile );
                window.toFront();
            } );
        }
    }

    private void addCanvas(final Canvas canvas) {
        int count = 0;

        String packageName = canvas.getPackage().getName();

        for (Component canv : tabbedPane.getComponents()) {
            if (canv instanceof Canvas && packageName.equals(((Canvas) canv).getPackage().getName())) {
                count++;
            }
        }

        if (count > 0) {
            packageName = packageName + " (" + (count + 1) + ")";
            canvas.setTitle(packageName);
        }

        tabbedPane.addTab( packageName, null, canvas, canvas.getPackage().getPath() );
        tabbedPane.setSelectedComponent( canvas );
        canvas.setStatusBarText( "Loaded package: " + canvas.getPackage().getPath() );
    }

    /**
     * Main method for module unit-testing.
     * 
     * @param args command line arguments
     */
    public static void main( final String[] args ) {
      
        if(getOsType() == OS.MAC)
          System.setProperty("apple.laf.useScreenMenuBar", "true");

        AppIcon.install();
      
        SwingUtilities.invokeLater( new Runnable() {
            @Override
            public void run() {
                createAndInitGUI( args );
            }
        } );
    }

    /**
     * Creates and displays the main application window.
     * 
     * @param args the arguments from the command line
     */
    static void createAndInitGUI( String[] args ) {
        assert SwingUtilities.isEventDispatchThread();

        // Some of the stuff in this method could be run on the main thread,
        // but running it in the EDT seems to not hurt. Creating new Canvas
        // instances combined with PropertyChangeListeners is definitely
        // unsafe in the main thread and has caused real problems.

        checkJavaVersion();

        RuntimeProperties.init();

        logger.info( "Settings: {}", RuntimeProperties.getSettingsFile() );
        logger.info( "Work folder: {}", RuntimeProperties.getWorkFolder() );

        Look.getInstance().initDefaultLnF();

        final Editor window = createWindow();
        final boolean commandLine = args.length > 0 && args[ 0 ].equals( "-p" );
        final List<Path> notOpened = commandLine ? List.of() : window.openLastSession( args.length > 0 );
        
        if ( args.length > 0 ) {

            if ( commandLine ) {

                // relative to the folder it was started in, like the file below
                File folder = new File( args.length == 3 ? args[ 2 ] : System.getProperty( "user.dir" ) );
                String dir = folder.getAbsolutePath() + File.separator;

                Synthesizer.parseFromCommandLine( dir, args[ 1 ] );

            } else {

                logger.info( args[ 0 ] + " read from command line." );

                File file = new File( args[ 0 ] ).getAbsoluteFile();

                if ( file.exists() ) {
                    window.openFile( file );
                }
            }

        }

        window.updateWindowTitle();

        //restore window location, size and state
        final String[] bs = RuntimeProperties.getSchemeEditorWindowProps().split( ";" );

        SwingUtilities.invokeLater( new Runnable() {
            @Override
            public void run() {
                int x = bs[ 0 ] != null && bs[ 0 ].length() > 0 ? Integer.parseInt( bs[ 0 ] ) : window.getLocationOnScreen().x;
                int y = bs[ 1 ] != null && bs[ 1 ].length() > 0 ? Integer.parseInt( bs[ 1 ] ) : window.getLocationOnScreen().y;
                int w = bs[ 2 ] != null && bs[ 2 ].length() > 0 ? Integer.parseInt( bs[ 2 ] ) : window.getSize().width;
                int h = bs[ 3 ] != null && bs[ 3 ].length() > 0 ? Integer.parseInt( bs[ 3 ] ) : window.getSize().height;
                int s = bs[ 4 ] != null && bs[ 4 ].length() > 0 ? Integer.parseInt( bs[ 4 ] ) : window.getState();

                window.setBounds( x, y, w, h );

                window.setExtendedState( s );
            }
        } );

        window.setVisible( true );

        /* ******************** Init Factories ******************** */
        SpecGenerator.init();
        XMLSpecGenerator.init();

        // not before the tabs are back, or exiting would save only some of them
        quitThroughExit( window );
        openFilesFromFinder( window );
        if ( !commandLine ) {
            window.saveOnShutdown();
        }

        if ( !notOpened.isEmpty() ) {
            SwingUtilities.invokeLater( () -> window.tellNotOpened( notOpened ) );
        }

        if ( RuntimeProperties.isCleanInstall() && !commandLine ) {
            // after the window has its place, and a file from Finder is open
            SwingUtilities.invokeLater( () -> {
                if ( window.getCanvases().isEmpty() ) {
                    DemoPackagesDialog.offer( window );
                }
            } );
        } else if ( !commandLine ) {
            SwingUtilities.invokeLater( () -> UpdateDialog.checkDaily( window ) );
        }
    }

    /**
     * Opens what was open when the editor was last closed.
     *
     * @param packageGiven whether a package to open was given at the start
     * @return the copies of unsaved schemes that could not be opened
     */
    private List<Path> openLastSession( boolean packageGiven ) {
        session = Session.open( RuntimeProperties.getSettingsFolder() ).orElse( null );

        Optional<Session.State> last = session == null ? Optional.empty() : session.load();
        if ( last.isPresent() ) {
            return restoreSession( session, last.get() );
        }

        // a second editor, or the first start of a version with sessions
        if ( !packageGiven ) {
            for ( String packageFile : RuntimeProperties.getPrevOpenPackages() ) {
                File f = new File( packageFile );
                if ( f.exists() ) {
                    logger.debug( "Found package file name {} from the configuration file.", packageFile );
                    openPackage( f );
                }
            }
        }
        return List.of();
    }

    private void tellNotOpened( List<Path> copies ) {
        StringBuilder message = new StringBuilder( "These schemes with unsaved changes could not be opened again.\n"
                + "They are kept in:" );
        for ( Path copy : copies ) {
            message.append( "\n    " ).append( copy );
        }
        JOptionPane.showMessageDialog( this, message, "Unsaved Changes", JOptionPane.WARNING_MESSAGE );
    }

    /*
     * Still likely to fail with "UnsupportedClassVersionError"
     */
    private static void checkJavaVersion() {
        logger.info( "Java Version: {}", org.apache.commons.lang3.SystemUtils.JAVA_VERSION );

        if ( !org.apache.commons.lang3.SystemUtils.isJavaVersionAtLeast(JavaVersion.JAVA_17) ) {

            String message = String.format("CoCoViLa requires at least Java %s to run!", JavaVersion.JAVA_17);
            logger.error( message );
            //for those who start the program w/o the console --
            //try to show this error message in a dialog, not just die silently
            try {
                JOptionPane.showMessageDialog(null, message, "Error", JOptionPane.ERROR_MESSAGE);
            } finally {
                System.exit( 1 );
            }
        }
    }

    public void openOptionsDialog() {
        OptionsDialog o = new OptionsDialog( Editor.this );
        o.setVisible( true );
        repaint();
    }

    public VPackage getCurrentPackage() {
        if ( getCurrentCanvas() != null ) {
            return getCurrentCanvas().getPackage();
        }
        return null;
    }

    public Canvas getCurrentCanvas() {
        return (Canvas) tabbedPane.getSelectedComponent();

    }

    @Override
    public void stateChanged( ChangeEvent e ) {
        refreshUndoRedo();
        Canvas canvas = getCurrentCanvas();
        if ( canvas != null ) {
            gridCheckBox.setSelected( canvas.isGridVisible() );
            ctrlCheckBox.setSelected( canvas.isCtrlPanelVisible() );
            canvas.drawingArea.repaint();
            canvas.drawingArea.requestFocusInWindow();
        }

        updateWindowTitle();
    }

    /**
     * Updates the title of the window to reflect current scheme name.
     */
    public void updateWindowTitle() {
        String windowTitle = WINDOW_TITLE;
        
        Canvas canvas = getCurrentCanvas();
        if ( canvas != null ) {
            String packageName = canvas.getPackage().getName();
            String schemeTitle = canvas.getSchemeTitle();
            int idx = tabbedPane.getSelectedIndex();
            
            if( schemeTitle != null ) {
                windowTitle = schemeTitle + " - " + packageName + " - " + WINDOW_TITLE;
                tabbedPane.setTitleAt( idx, schemeTitle );
            } else {
                tabbedPane.setTitleAt( idx, packageName ); 
                windowTitle = packageName + " - " + WINDOW_TITLE;
            }
        }
        
        setTitle( windowTitle );
    }

    static Editor createWindow() {
        s_instance = new Editor();
        return s_instance;
    }

    public static Editor getInstance() {
        return s_instance;
    }

    /**
     * Updates Undo and Redo actions. When a new scheme tab is selected/opened
     * or an action that modifies the scheme is performed the undo and redo
     * action objects have to be updated to reflect the current state, this
     * includes presentation name and enabled/disabled status.
     */
    public void refreshUndoRedo() {
        Canvas canvas = getCurrentCanvas();
        if ( canvas != null ) {
            UndoManager um = canvas.undoManager;
            undoAction.setEnabled( !canvas.isActionInProgress() && um.canUndo() );
            redoAction.setEnabled( !canvas.isActionInProgress() && um.canRedo() );
            undoAction.putValue( Action.NAME, um.getUndoPresentationName() );
            redoAction.putValue( Action.NAME, um.getRedoPresentationName() );
        } else {
            undoAction.setEnabled( false );
            redoAction.setEnabled( false );
            undoAction.putValue( Action.NAME, Menu.UNDO );
            redoAction.putValue( Action.NAME, Menu.REDO );
        }
    }

    /**
     * Shows the scheme search dialog.
     */
    public void showSchemeSearchDialog() {
        SchemeSearchDialog.getDialog().show();
    }

    public Canvas newSchemeTab(VPackage pkg, InputStream inputStream) {
        assert SwingUtilities.isEventDispatchThread();

        Canvas c = new Canvas(pkg,
                new File(pkg.getPath()).getParent() + File.separator);
        c.loadScheme(inputStream);
        addCanvas(c);
        return c;
    }

    public Canvas newSchemeTab(VPackage pkg, String pathToScheme) {
        Canvas c;
        try {
            c = newSchemeTab( pkg, new FileInputStream( pathToScheme ) );
            c.setLastScheme( pathToScheme );
            updateWindowTitle();
        } catch ( FileNotFoundException e ) {
            return null;
        }
        return c;
    }
    
    public void closeSchemeTab( Canvas canv ) {
        if ( canv == null )
            return;
        canv.destroy();
        tabbedPane.remove(canv);
        tabbedPane.closeDetached(canv);
        if (tabbedPane.getTabCount() > 0) {
            getCurrentCanvas().drawingArea.grabFocus();
        }
    }

    /**
     * Closes the given tab
     */
    void closeCanvas( Canvas canv ) {
        RuntimeProperties.removeOpenPackage( canv.getPackage().getPath() );
        closeSchemeTab( canv );
    }

    /**
     * Closes current tab
     */
    public void closeCurrentCanvas() {
        closeCanvas( getCurrentCanvas() );
    }

    /**
     * @return the aListener
     */
    EditorActionListener getActionListener() {
        if( aListener == null )
            aListener = new EditorActionListener();
        
        return aListener;
    }

}
