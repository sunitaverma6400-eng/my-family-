"""Cleaning of speech-to-text output."""
import re

# Whisper sometimes "hears" these in silence or noise. Only dropped when the clip is very short.
_HALLUCINATIONS = {
    "thank you", "thank you.", "thanks for watching", "thanks for watching!", "you", "bye", "bye.", "okay", "ok",
    "धन्यवाद", "शुक्रिया", "धन्यवाद।", "thank you for watching", "subtitles by the amara.org community",
    "अमारा.org समुदाय द्वारा उपशीर्षक",
}


def clean_transcript(text, seconds):
    t = re.sub(r"\s+", " ", str(text or "")).strip()
    if seconds < 2.5 and t.lower().strip(" .!।") in {h.strip(" .!।") for h in _HALLUCINATIONS}:
        return ""
    return t
