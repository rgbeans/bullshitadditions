package com.rgbeans.bullshit.schematichelper;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

/** A standalone installer so a locked mod JAR can be replaced after the game exits. */
public final class HelperUpdateInstaller {
    private static final String CLASS_FILE = HelperUpdateInstaller.class.getName().replace('.', '/') + ".class";

    private HelperUpdateInstaller() {}

    static void schedule(Path current, Path staged, String originalDigest, String expectedDigest) throws IOException {
        Path installer = Files.createTempDirectory("bsa-helper-installer-");
        try {
            Path classFile = installer.resolve(CLASS_FILE);
            Files.createDirectories(classFile.getParent());
            try (var bytes = HelperUpdateInstaller.class.getResourceAsStream("/" + CLASS_FILE)) {
                if (bytes == null) throw new IOException("Missing helper installer class");
                Files.copy(bytes, classFile);
            }
            Runtime.getRuntime().addShutdownHook(new Thread(
                    () -> installOnShutdown(current, staged, originalDigest, expectedDigest, installer),
                    "Bullshit Additions helper installer"));
        } catch (IOException | RuntimeException exception) {
            cleanInstaller(installer);
            throw exception;
        }
    }

    private static void installOnShutdown(Path current, Path staged, String originalDigest, String expectedDigest,
                                          Path installer) {
        try {
            replace(current, staged, originalDigest, expectedDigest);
        } catch (FileSystemException exception) {
            // Windows and some launchers keep the original JAR open until the JVM exits.
            try {
                Path java = Path.of(System.getProperty("java.home"), "bin", "java");
                if (!Files.isRegularFile(java)) java = java.resolveSibling("java.exe");
                new ProcessBuilder(java.toString(), "-cp", installer.toString(), HelperUpdateInstaller.class.getName(),
                        Long.toString(ProcessHandle.current().pid()), current.toString(), staged.toString(),
                        originalDigest, expectedDigest, installer.toString()).inheritIO().start();
                return;
            } catch (IOException | RuntimeException launchFailure) {
                System.err.println("Could not start the Schematic Helper update installer: " + launchFailure);
            }
        } catch (IOException exception) {
            System.err.println("Could not install the Schematic Helper update: " + exception);
        }
        cleanInstaller(installer);
        delete(staged);
    }

    public static void main(String[] args) {
        if (args.length != 6) return;
        Path staged = Path.of(args[2]);
        Path installer = Path.of(args[5]);
        try {
            var parent = ProcessHandle.of(Long.parseLong(args[0]));
            if (parent.isPresent()) parent.get().onExit().get(60, TimeUnit.SECONDS);
            replace(Path.of(args[1]), staged, args[3], args[4]);
        } catch (Exception exception) {
            System.err.println("Could not install the Schematic Helper update: " + exception);
        } finally {
            cleanInstaller(installer);
            delete(staged);
        }
    }

    static void replace(Path current, Path staged, String originalDigest, String expectedDigest) throws IOException {
        if (!current.getParent().equals(staged.getParent())) throw new IOException("The update must be next to the installed JAR");
        Path lockFile = current.resolveSibling(".bsa-helper-update.lock");
        try (var channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             var lock = channel.lock()) {
            if (!Files.isRegularFile(current, LinkOption.NOFOLLOW_LINKS)
                    || !Files.isRegularFile(staged, LinkOption.NOFOLLOW_LINKS)
                    || !digest(current).equals(originalDigest) || !digest(staged).equals(expectedDigest)) {
                throw new IOException("The installed or staged helper changed before installation");
            }
            Files.move(staged, current, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static String digest(Path jar) throws IOException {
        try {
            var sha256 = MessageDigest.getInstance("SHA-256");
            try (var input = new DigestInputStream(Files.newInputStream(jar), sha256)) {
                input.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(sha256.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static void cleanInstaller(Path installer) {
        for (Path path = installer.resolve(CLASS_FILE); !path.equals(installer); path = path.getParent()) delete(path);
        delete(installer);
    }

    private static void delete(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            System.err.println("Could not clean up a Schematic Helper update file: " + exception);
        }
    }
}
