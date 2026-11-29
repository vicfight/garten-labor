package agent;

public interface Agent {
    int act(float[] obs);
    float[] getState();
    void setState(float[] s);
    String name();
}
