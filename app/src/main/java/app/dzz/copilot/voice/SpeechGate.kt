package app.dzz.copilot.voice

/**
 * Tells speech from room noise for the latency meter, on any microphone.
 *
 * It learns the noise floor (falls fast to quiet levels, rises very slowly) and calls a frame
 * "speech" only when it is clearly above that floor and above an absolute minimum, for
 * [minFrames] frames in a row (60 ms with 20 ms frames). A fan, a TV in the next room or the hiss of
 * a far microphone therefore never counts as the user still talking.
 */
class SpeechGate(
    private val minRms: Double = 420.0,
    private val overFloor: Double = 3.0,
    private val minFrames: Int = 3,
) {
    var floor = 200.0
        private set
    private var run = 0

    /** Feed one frame's RMS; true while the user is speaking. */
    fun push(rms: Double): Boolean {
        floor = if (rms < floor) 0.8 * floor + 0.2 * rms else floor + 0.002 * (rms - floor)
        val loud = rms >= maxOf(minRms, floor * overFloor)
        run = if (loud) run + 1 else 0
        return run >= minFrames
    }

    fun reset() {
        run = 0
    }
}
