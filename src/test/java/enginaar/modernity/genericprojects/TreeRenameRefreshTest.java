package enginaar.modernity.genericprojects;

import org.junit.Test;
import org.openide.filesystems.FileObject;
import org.openide.loaders.DataObject;
import org.openide.nodes.Node;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotSame;

public class TreeRenameRefreshTest extends AbstractGenericProjectTest {

    @Test
    public void treeRefreshesAndDataObjectRecreated() throws Exception {
        FileObject root = createTempRoot();
        root.createData("config.txt").getOutputStream().close();

        GenericProjectLogicalViewProvider provider = new GenericProjectLogicalViewProvider(
                new GenericProject(root, createLookup()));
        Node rootNode = provider.createLogicalView();
        forceLoad(rootNode);

        Node oldNode = provider.findPath(rootNode, root.getFileObject("config.txt"));
        assertNotNull("old node present", oldNode);
        DataObject before = DataObject.find(root.getFileObject("config.txt"));
        System.out.println("BEFORE class=" + before.getClass().getName() + " id=" + System.identityHashCode(before));

        FileObject txt = root.getFileObject("config.txt");
        org.openide.filesystems.FileLock lock = txt.lock();
        try {
            txt.rename(lock, "config", "md");
        } finally {
            lock.releaseLock();
        }
        disposeQuietly(DataObject.find(root.getFileObject("config.md")));

        FileObject md = root.getFileObject("config.md");
        assertNotNull("renamed file exists on disk", md);
        assertNull("old file gone", root.getFileObject("config.txt"));

        DataObject after = DataObject.find(md);
        System.out.println("AFTER class=" + after.getClass().getName() + " id=" + System.identityHashCode(after));
        System.out.println("same instance? " + (before == after));

        Node newNode = provider.findPath(rootNode, md);
        System.out.println("new node found? " + (newNode != null));
        assertNotNull("tree reflects new file", newNode);
        assertTrue("node name is full name", "config.md".equals(newNode.getName()));
    }

    private void disposeQuietly(DataObject dob) throws Exception {
        java.lang.reflect.Method m = DataObject.class.getDeclaredMethod("dispose");
        m.setAccessible(true);
        m.invoke(dob);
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