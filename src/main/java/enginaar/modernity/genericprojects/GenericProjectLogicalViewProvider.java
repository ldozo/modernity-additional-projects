package enginaar.modernity.genericprojects;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.awt.Image;
import javax.swing.Icon;
import org.netbeans.spi.project.ui.LogicalViewProvider;
import org.openide.filesystems.FileLock;
import org.openide.filesystems.FileObject;
import org.openide.loaders.DataFolder;
import org.openide.loaders.DataObject;
import org.openide.nodes.FilterNode;
import org.openide.nodes.Node;
import org.openide.util.ImageUtilities;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

/**
 * {@link LogicalViewProvider} for {@link GenericProject}.
 * <p>
 * The logical view delegates to the standard {@link DataFolder} node of the
 * wrapped directory, so the project tree simply reflects the folder contents
 * using NetBeans' default data-object nodes. Internal project files
 * ({@code nbproject}, {@code .netbeans-folder-project}, {@code .git}) are
 * filtered out of the tree. {@code findPath} locates the node corresponding
 * to a given target file.
 *
 * @author Kenan Erarslan (kenan@enginaar.com)
 */
public class GenericProjectLogicalViewProvider
        implements LogicalViewProvider {

    private static final Logger LOG = Logger.getLogger(GenericProjectLogicalViewProvider.class.getName());

    private static final Set<String> HIDDEN_NAMES = Set.of(
            "nbproject",
            ".netbeans-folder-project",
            ".git");

    private final GenericProject project;

    /**
     * Creates a logical view provider for the given project.
     *
     * @param project the generic project whose folder is shown
     */
    public GenericProjectLogicalViewProvider(
            GenericProject project) {

        this.project = project;
    }

    @Override
    public Node createLogicalView() {
        Node original = DataFolder.findFolder(project.getProjectDirectory()).getNodeDelegate();
        return new ProjectNode(original, project);
    }

    @Override
    public Node findPath(
            Node root,
            Object target) {
        if (target instanceof FileObject fo) {
            return findNode(root, fo);
        }
        return null;
    }

    private Node findNode(Node root, FileObject target) {
        FileObject file = root.getLookup().lookup(FileObject.class);
        if (file != null && file.equals(target)) {
            return root;
        }
        Node[] children = root.getChildren().getNodes();
        for (Node child : children) {
            Node found = findNode(child, target);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static boolean isHidden(Node node) {
        return HIDDEN_NAMES.contains(node.getName());
    }

    /**
     * Root node of the project tree. Git repositories show the Git repository
     * icon, all other generic projects keep the normal folder icon of the
     * wrapped directory. The generic project is exposed in the lookup.
     */
    private static final class ProjectNode extends FilterNode {

        private final GenericProject project;

        ProjectNode(Node original, GenericProject project) {
            super(original, new FilteredChildren(original),
                    new ProxyLookup(Lookups.singleton(project), original.getLookup()));
            this.project = project;
        }

        @Override
        public Image getIcon(int type) {
            if (isGit()) {
                Icon icon = GenericProjectIcons.gitIcon();
                if (icon != null) {
                    return ImageUtilities.icon2Image(icon);
                }
            }
            return super.getIcon(type);
        }

        @Override
        public Image getOpenedIcon(int type) {
            if (isGit()) {
                Icon icon = GenericProjectIcons.gitIcon();
                if (icon != null) {
                    return ImageUtilities.icon2Image(icon);
                }
            }
            return super.getOpenedIcon(type);
        }

        private boolean isGit() {
            FileObject dir = project.getProjectDirectory();
            return dir != null && dir.getFileObject(".git") != null;
        }
    }

    /**
     * Regular tree node for a visible child. Keeps the default file/folder
     * icons while continuing the filtering on its own children.
     * <p>
     * Renaming a data file allows the extension to be changed as well: the
     * node name is the full file name ({@code name.ext}), and
     * {@link #setName(String)} renames the underlying file, splitting the
     * typed value into its base name and extension.
     */
    private static final class ChildNode extends FilterNode {

        ChildNode(Node original) {
            super(original, new FilteredChildren(original));
        }

        @Override
        public String getName() {
            FileObject fo = getLookup().lookup(FileObject.class);
            if (fo != null && fo.isData()) {
                return fo.getNameExt();
            }
            return super.getName();
        }

        @Override
        public void setName(String name) {
            if (name == null || name.trim().isEmpty()) {
                throw new IllegalArgumentException(name);
            }
            FileObject fo = getLookup().lookup(FileObject.class);
            if (fo == null || fo.isFolder()) {
                super.setName(name);
                return;
            }
            String oldName = getName();
            String base;
            String ext;
            int dot = name.lastIndexOf('.');
            if (dot <= 0) {
                if (name.startsWith(".")) {
                    base = name;
                    ext = "";
                } else {
                    base = name;
                    ext = fo.getExt();
                }
            } else if (dot == name.length() - 1) {
                base = name.substring(0, dot);
                ext = "";
            } else {
                base = name.substring(0, dot);
                ext = name.substring(dot + 1);
            }
            FileObject parent = fo.getParent();
            try {
                FileLock lock = fo.lock();
                try {
                    fo.rename(lock, base, ext);
                } finally {
                    lock.releaseLock();
                }
            } catch (IOException ex) {
                throw new IllegalArgumentException(ex);
            }
            String newName = ext.isEmpty() ? base : base + "." + ext;
            FileObject renamed = parent != null ? parent.getFileObject(newName) : null;
            if (renamed != null) {
                try {
                    DataObject dob = DataObject.find(renamed);
                    if (dob != null) {
                        forceDataObjectRefresh(parent, dob);
                    }
                } catch (IOException ex) {
                    LOG.log(Level.FINE, "Could not refresh data object after rename", ex);
                }
            }
            fireNameChange(oldName, getName());
        }
    }

    /**
     * Forces NetBeans to re-recognize a renamed data file under its new
     * extension. {@link FileObject#rename} keeps the existing (stale)
     * {@link DataObject} in the pool, so its open/editor cookie stays bound to
     * the old file type. Mirroring NetBeans' own
     * {@code DataNode.ExtensionProperty}, the stale object is disposed (via
     * reflection, since {@code DataObject.dispose()} is protected) and the
     * parent folder is asked to rescan, so a fresh {@code DataObject} of the
     * new type is created and the appropriate editor becomes active.
     */
    private static void forceDataObjectRefresh(FileObject folder, DataObject dob) {
        try {
            Method dispose = DataObject.class.getDeclaredMethod("dispose");
            dispose.setAccessible(true);
            dispose.invoke(dob);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.log(Level.WARNING, "Could not dispose data object after rename", ex);
        }
        try {
            Class<?> folderList = Class.forName("org.openide.loaders.FolderList");
            Method changed = folderList.getDeclaredMethod("changedDataSystem", FileObject.class);
            changed.setAccessible(true);
            changed.invoke(null, folder);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.log(Level.FINE, "Folder rescan unavailable after rename", ex);
        }
    }

    /**
     * Children that drop the internal project files from the tree.
     */
    private static final class FilteredChildren extends FilterNode.Children {

        FilteredChildren(Node original) {
            super(original);
        }

        @Override
        protected Node[] createNodes(Node key) {
            if (isHidden(key)) {
                return new Node[0];
            }
            return new Node[]{new ChildNode(key)};
        }
    }
}
