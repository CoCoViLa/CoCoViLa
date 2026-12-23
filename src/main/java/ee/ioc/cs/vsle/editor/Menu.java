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

/**
 * Created by IntelliJ IDEA. User: AASMAAUL Date: 13.01.2004 Time: 13:28:25
 */
public class Menu {

    // Menu names.
    public static final String MENU_FILE = "File";
    public static final String MENU_EDIT = "Edit";
    public static final String MENU_VIEW = "View";
    public static final String MENU_PACKAGE = "Package";
    public static final String MENU_SCHEME = "Scheme";
    public static final String MENU_TOOLS = "Tools";
    public static final String MENU_OPTIONS = "Options";
    public static final String MENU_HELP = "Help";
    public static final String MENU_LAF = "L'n'F";
    public static final String MENU_ORDER = "Order";

    // Menu item names.
    // FILE
    public static final String NEW_SCHEME = "New Scheme";
    public static final String SAVE_SCHEME = "Save Scheme";
    public static final String SAVE_SCHEME_AS = "Save Scheme As...";
    public static final String EXPORT_MENU = "Export";
    public static final String IMPORT_MENU = "Import";
    public static final String EXPORT_CLASS = "As Class";
    public static final String EXPORT_SCHEME_AS_OBJECT = "Selection as Object...";
    public static final String EXPORT_SCHEME = "As Metaclass...";
    public static final String EXPORT_TO_PACKAGE = "To Package";
    public static final String EXPORT_WINDOW_GRAPHICS = "Window Graphics";
    public static final String IMPORT_FROM_PACKAGE = "From Package";
    public static final String CREATE_PACKAGE = "Create Package";
    public static final String SELECT_PACKAGE = "Select Package";
    public static final String LOAD_SCHEME = "Load Scheme";
    public static final String RELOAD_SCHEME = "Reload Scheme";
    public static final String DELETE_FROM_PACKAGE = "Delete From Package";
    public static final String PRINT = "Print";
    public static final String EXIT = "Exit";
    public static final String DELETE_SCHEME = "Delete Scheme";

    // EDIT
    public static final String UNDO = "Undo";
    public static final String REDO = "Redo";
    public static final String SELECT_ALL = "Select All";
    public static final String CLEAR_ALL = "Clear All";
    public static final String CLASS_PROPERTIES = "Class Properties";
    public static final String SCHEME_FIND = "Find...";

    // VIEW
    public static final String GRID = "Grid";
    public static final String SHOW_PORTS = "Ports";
    public static final String SHOW_NAMES = "Object Names";
    public static final String CONTROL_PANEL = "Controls";
    
    // PACKAGE
    public static final String LOAD = "Load";
    public static final String CLOSE = "Close";
    public static final String CLOSE_ALL = "Close All";
    public static final String RELOAD = "Reload";
    public static final String INFO = "Info";
    public static final String BROWSE_PACKAGE = Editor.getOsType() == Editor.OS.MAC ? "Open in Finder" : "Explore Folder";
    public static final String RECENT = "Recent";

    // SCHEME
    public static final String SPECIFICATION = "Specification...";
    public static final String EXTEND_SPEC = "Extend...";
    public static final String RUN = "Run";
    public static final String PROPAGATE_VALUES = "Propagate";
    public static final String COMPUTE_GOAL = "Compute Goal";
    public static final String SCHEME_VALUES = "Values...";
    public static final String SCHEMEOPTIONS = "Options...";

    //TOOLS
    public static final String EXPERT_TABLE = "Expert System Shell";
    public static final String CLASS_EDITOR = "Class Editor";
    public static final String SHOW_ALGORITHM = "Show Algorithm";
    public static final String VIEW_THREADS = "View Threads";
    public static final String JAVA_CONSOLE = "Open Java Console";
    
    // OPTIONS
    public static final String SETTINGS = "Settings";
    public static final String FONTS = "Fonts";
    public static final String SAVE_SETTINGS = "Save As Default";

    // HELP
    public static final String DOCS = "Docs";
    public static final String DEMO_PACKAGES = "Download Demo Packages";
    public static final String UPDATES = "Check for Updates";

    // Object popup menu item names.
    public static final String CLONE = "Clone";
    public static final String FIXED = "Fixed";
    public static final String HLPORTS = "Port Highlighting";
    public static final String SHPORTS = "Port Show/Hide";
    public static final String PROPERTIES = "Properties";
    public static final String GROUP = "Group";
    public static final String UNGROUP = "Ungroup";
    public static final String ADD_BREAKPOINT = "Add Breakpoint";
    public static final String REMOVE_BREAKPOINT = "Remove Breakpoint";

    public static final String DELETE = "Delete";
    public static final String DELETE_REL = "Delete Relation";
    public static final String BACKWARD = "Backward One";
    public static final String FORWARD = "Forward One";
    public static final String TOBACK = "To Back";
    public static final String TOFRONT = "To Front";
    public static final String MAKECLASS = "Make Class";
    public static final String VIEWCODE = "View Code";
    public static final String OBJ_SPEC = "Extend Spec";
    public static final String SHOW_VALUES = "Show Values";
    public static final String CLASSPAINTER = "Enable External Painters";
    public static final String ROTATION = "Rotate";
    public static final String ROTATE_CW = "90 deg CW";
    public static final String ROTATE_CCW = "90 deg CCW";
    public static final String ROTATE_ANGLE = "Angle...";

    public static final String SET_AS_SUPER = "Set As Super";
    public static final String UNSET_AS_SUPER = "Unset As Super";

    // Action command names.
    public static final String OBJECT_DELETE = "ObjectDelete";
    public static final String RELATION_DELETE = "RelationDelete";
    public static final String ADDBREAKPOINT = "AddBreakpoint";
    public static final String REMOVEBREAKPOINT = "RemoveBreakpoint";
}
