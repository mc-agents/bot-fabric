package kr.junhyung.mcagents.botfabric.render;

/** An image that remembers the PNG it was decoded from, so that its pixels can be let go of. */
public interface EncodedImage {

    /** The PNG, or null for an image nobody asked to remember. */
    byte[] botfabric$png();

    void botfabric$png(byte[] png);
}
