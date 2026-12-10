package android.content;

import java.io.File;

/** JVM test substitute for the one Android API used by PackingList. */
public abstract class Context {
    public abstract File getFilesDir();
}
