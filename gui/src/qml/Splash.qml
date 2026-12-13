import QtQuick
import QtMultimedia

// Splash screen: shows a picture first. A click plays the intro video.
// When the video ends (or is clicked again), "finished" is sent.
// Put splash.jpg and intro.mp4 in the same folder as this file.
Rectangle {
    id: splash
    color: "black"

    property bool introStarted: false
    signal finished()

    // Picture shown first
    Image {
        id: photo
        anchors.fill: parent
        source: "splash.jpg"
        fillMode: Image.PreserveAspectFit
        visible: !splash.introStarted
    }

    Text {
        anchors.horizontalCenter: parent.horizontalCenter
        anchors.bottom: parent.bottom
        anchors.bottomMargin: 40
        text: "Click to start"
        color: "white"
        font.pixelSize: 28
        visible: !splash.introStarted
    }

    // Intro video
    VideoOutput {
        id: videoOut
        anchors.fill: parent
        fillMode: VideoOutput.PreserveAspectFit
        visible: splash.introStarted
    }

    MediaPlayer {
        id: player
        source: "intro.mp4"
        videoOutput: videoOut
        audioOutput: AudioOutput {}

        onPlaybackStateChanged: {
            if (playbackState === MediaPlayer.StoppedState && splash.introStarted)
                splash.finished()
        }
    }

    MouseArea {
        anchors.fill: parent
        onClicked: {
            if (!splash.introStarted) {
                splash.introStarted = true
                player.play()
            } else {
                player.stop()   // click during the intro skips it
            }
        }
    }
}
