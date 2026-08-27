package enginaar.modernity.genericprojects;

import java.io.OutputStream;
import org.junit.Test;
import org.openide.filesystems.FileObject;
import org.openide.nodes.Node;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for the extension-aware rename behaviour of the logical view
 * child nodes: a typed full file name may change the extension as well.
 *
 * @author Kenan Erarslan (kenan@enginaar.com)
 */
public class ChildNodeRenameTest extends AbstractGenericProjectTest {

    @Test
    public void nameIncludesExtension() throws Exception {
        FileObject root = createTempRoot();
        root.createData("config.yaml").getOutputStream().close();

        Node node = findNode(root, "config.yaml");
        assertEquals("config.yaml", node.getName());
    }

    @Test
    public void renameCanChangeExtension() throws Exception {
        FileObject root = createTempRoot();
        root.createData("config.yaml").getOutputStream().close();

        Node node = findNode(root, "config.yaml");
        node.setName("renamed.txt");

        assertFalse("old file must be gone", root.getFileObject("config.yaml") != null);
        FileObject renamed = root.getFileObject("renamed.txt");
        assertNotNull("new file must exist", renamed);
    }

    @Test
    public void renameKeepsExtensionWhenOnlyNameChanges() throws Exception {
        FileObject root = createTempRoot();
        root.createData("config.yaml").getOutputStream().close();

        Node node = findNode(root, "config.yaml");
        node.setName("renamed");

        FileObject renamed = root.getFileObject("renamed.yaml");
        assertNotNull("extension must be preserved", renamed);
    }

    @Test
    public void trailingDotRemovesExtension() throws Exception {
        FileObject root = createTempRoot();
        root.createData("config.yaml").getOutputStream().close();

        Node node = findNode(root, "config.yaml");
        node.setName("plain.");

        FileObject renamed = root.getFileObject("plain");
        assertNotNull("extension must be removed", renamed);
        assertTrue("file must be a data file", renamed.isData());
    }

    @Test
    public void leadingDotCreatesDotFile() throws Exception {
        FileObject root = createTempRoot();
        root.createData("config.yaml").getOutputStream().close();

        Node node = findNode(root, "config.yaml");
        node.setName(".gitignore");

        FileObject renamed = root.getFileObject(".gitignore");
        assertNotNull("dot file must exist", renamed);
    }

    private Node findNode(FileObject root, String name) throws Exception {
        GenericProjectLogicalViewProvider provider = new GenericProjectLogicalViewProvider(
                new GenericProject(root, createLookup()));
        FileObject target = root.getFileObject(name);
        Node rootNode = provider.createLogicalView();
        forceLoad(rootNode);
        Node found = provider.findPath(rootNode, target);
        assertNotNull("node must be found: " + name, found);
        return found;
    }

    private void forceLoad(Node node) {
        node.getChildren().getNodesCount(true);
        for (Node child : node.getChildren().getNodes()) {
            forceLoad(child);
        }
    }

    private org.openide.util.Lookup createLookup() {
        return new org.openide.util.lookup.AbstractLookup(
                new org.openide.util.lookup.InstanceContent());
    }
}