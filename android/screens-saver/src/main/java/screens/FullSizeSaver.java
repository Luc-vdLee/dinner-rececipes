package screens;

import app.cash.paparazzi.Snapshot;
import app.cash.paparazzi.SnapshotHandler;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/** Writes each Paparazzi snapshot as a full-size PNG into a folder. */
public final class FullSizeSaver implements SnapshotHandler {
    private final File dir;

    public FullSizeSaver(File dir) { this.dir = dir; dir.mkdirs(); }

    @Override public FrameHandler newFrameHandler(Snapshot snapshot, int frameCount, int fps) {
        String name = snapshot.getName() == null ? "screen" : snapshot.getName();
        return new FrameHandler() {
            @Override public void handle(BufferedImage image) {
                try { ImageIO.write(image, "png", new File(dir, name + ".png")); }
                catch (IOException e) { throw new RuntimeException(e); }
            }
            @Override public void close() {}
        };
    }

    @Override public void close() {}
}
