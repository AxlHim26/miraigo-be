"""Adds the reading and listening sections to the N5 and N4 mock exams and records the listening audio.

    python scripts/build_reading_listening.py            # needs a VOICEVOX engine on localhost:50021 and ffmpeg

The questions below were written for this project and have NOT been checked by a Japanese teacher; the
exams stay hidden from learners until a lecturer approves them. Voices: VOICEVOX:四国めたん (F),
VOICEVOX:玄野武宏 (M), VOICEVOX:春日部つむぎ (narrator); the app shows this credit next to the audio.
"""

from __future__ import annotations

import io
import json
import subprocess
import urllib.parse
import urllib.request
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
EXAMS = ROOT / "mock_tests"
AUDIO = ROOT / "src/main/resources/static/audio/jlpt"
ENGINE = "http://127.0.0.1:50021"
VOICES = {"F": 2, "M": 11, "N": 8}
PAUSE_LINES, PAUSE_ASK = 0.6, 1.1


def q(prompt, options, answer, explanation, passage=None):
    return {"prompt": prompt, "options": options, "answer": answer, "explanation": explanation, "passage": passage}


def listening(script, ask, options, answer, note):
    """script: [(speaker, text)]; ask: the question the narrator reads, or None for a single utterance."""
    return {"script": script, "ask": ask, "options": options, "answer": answer, "note": note}


CONTENT = {
    "N5-MOCK-1": {
        "durations": {"VOCABULARY": 20, "GRAMMAR_READING": 20, "READING": 20, "LISTENING": 30},
        "speed": 0.9,
        "reading": [
            q("わたしは　なんじに　うちを　でますか。",
              ["７じ", "７じはん", "８じ", "８じはん"], 3,
              "Đoạn văn: 7 giờ dậy, uống cà phê rồi 8 giờ ra khỏi nhà (「８じに　うちを　でます」).",
              "わたしは　まいあさ　７じに　おきます。それから　コーヒーを　のんで、８じに　うちを　でます。かいしゃまで　でんしゃで　３０ぷん　かかります。"),
            q("かいしゃまで　どうやって　いきますか。",
              ["バスで", "でんしゃで", "あるいて", "じてんしゃで"], 2,
              "「かいしゃまで　でんしゃで　３０ぷん」 nghĩa là đi làm bằng tàu điện.",
              "わたしは　まいあさ　７じに　おきます。それから　コーヒーを　のんで、８じに　うちを　でます。かいしゃまで　でんしゃで　３０ぷん　かかります。"),
            q("やまださんは　どうして　がっこうを　やすみますか。",
              ["かぜを　ひいたから", "ようじが　あるから", "おなかが　すいたから", "あめだから"], 1,
              "「かぜを　ひいたので、がっこうを　やすみます」: nghỉ học vì bị cảm.",
              "たなかさんへ\nきょうは　かぜを　ひいたので、がっこうを　やすみます。しゅくだいは　あした　もって　いきます。\nやまだ"),
            q("しゅくだいは　いつ　もって　いきますか。",
              ["きょう", "あした", "あさって", "らいしゅう"], 2,
              "「しゅくだいは　あした　もって　いきます」: mai mang bài tập đi.",
              "たなかさんへ\nきょうは　かぜを　ひいたので、がっこうを　やすみます。しゅくだいは　あした　もって　いきます。\nやまだ"),
            q("この　ひとは　おきなわで　なにを　しましたか。",
              ["やまに　のぼりました", "うみで　およぎました", "えいがを　みました", "かいものを　しました"], 2,
              "「うみで　およいで」: bơi ở biển.",
              "ことしの　なつやすみ、わたしは　かぞくと　おきなわへ　いきました。うみで　およいで、おいしい　ものを　たくさん　たべました。らいねんも　いきたいです。"),
            q("この　ひとは　らいねん　どう　したいですか。",
              ["おきなわへ　また　いきたい", "ほかの　ところへ　いきたい", "うちに　いたい", "うみが　きらいだ"], 1,
              "「らいねんも　いきたいです」: năm sau cũng muốn đi (Okinawa).",
              "ことしの　なつやすみ、わたしは　かぞくと　おきなわへ　いきました。うみで　およいで、おいしい　ものを　たくさん　たべました。らいねんも　いきたいです。"),
        ],
        "listening": [
            listening([("F", "すみません、この　くすりは　いつ　のみますか。"), ("M", "ごはんの　あとに　のんで　ください。いちにち　さんかいです。")],
                      "くすりは　いつ　のみますか。", ["ごはんの　まえ", "ごはんの　あと", "ねる　まえだけ", "あさだけ"], 2,
                      "Uống sau bữa ăn, ngày ba lần."),
            listening([("M", "あした　なんじに　あいましょうか。"), ("F", "九時は　どうですか。"), ("M", "九時は　ちょっと　はやいです。十時に　しましょう。"), ("F", "はい、わかりました。")],
                      "ふたりは　なんじに　あいますか。", ["９じ", "９じはん", "１０じ", "１１じ"], 3,
                      "9 giờ hơi sớm nên hẹn 10 giờ."),
            listening([("F", "おなかが　すきましたね。"), ("M", "じゃあ、ひるごはんを　たべに　いきましょう。"), ("F", "なにが　いいですか。"), ("M", "ラーメンは　どうですか。"),
                       ("F", "ラーメンは　きのう　たべました。"), ("M", "じゃあ、カレーに　しましょう。")],
                      "ふたりは　なにを　たべますか。", ["ラーメン", "カレー", "すし", "パン"], 2,
                      "Hôm qua đã ăn ramen nên chọn cà ri."),
            listening([("M", "この　ほんは　いくらですか。"), ("F", "八百円です。"), ("M", "じゃあ、二さつ　ください。"), ("F", "ぜんぶで　千六百円です。")],
                      "おとこの　ひとは　いくら　はらいますか。", ["８００えん", "１２００えん", "１６００えん", "２４００えん"], 3,
                      "Hai cuốn, mỗi cuốn 800 yên, tổng 1600 yên."),
            listening([("F", "すみません、えきは　どこですか。"), ("M", "あの　しろい　たてものの　となりです。"), ("F", "ありがとうございます。")],
                      "えきは　どこに　ありますか。", ["しろい　たてものの　となり", "ぎんこうの　まえ", "こうえんの　うしろ", "びょういんの　ちかく"], 1,
                      "Ga nằm cạnh tòa nhà màu trắng."),
            listening([("F", "おなまえは　なんですか。")], None, ["たなかです。", "３さいです。", "がくせいです。", "にほんじんです。"], 1,
                      "Hỏi tên nên trả lời tên."),
            listening([("M", "しゅくだいは　おわりましたか。")], None,
                      ["はい、おわりました。", "いいえ、おもしろいです。", "はい、おいしいです。", "いいえ、いきました。"], 1,
                      "Hỏi đã xong bài tập chưa nên trả lời đã xong."),
            listening([("F", "はじめまして。どうぞ　よろしく。")], None,
                      ["こちらこそ、よろしく　おねがいします。", "さようなら。", "いただきます。", "ごめんなさい。"], 1,
                      "Đáp lại lời chào làm quen."),
        ],
    },
    "N4-MOCK-1": {
        "durations": {"VOCABULARY": 25, "GRAMMAR_READING": 20, "READING": 35, "LISTENING": 35},
        "speed": 0.95,
        "reading": [
            q("パーティーは　なんじに　はじまりますか。", ["５時", "６時", "７時", "８時"], 3,
              "「６時からでは　なくて、７時から」: bắt đầu lúc 7 giờ.",
              "田中さんへ\n来週の　土曜日の　パーティーですが、時間が　かわりました。６時からでは　なくて、７時からに　なりました。場所は　おなじです。ケーキは　わたしが　買いますから、田中さんは　飲み物を　持って　きて　ください。\nよろしく　おねがいします。\n鈴木"),
            q("場所は　どう　なりましたか。", ["かわりました", "おなじです", "わかりません", "うちに　なりました"], 2,
              "「場所は　おなじです」: địa điểm không đổi.",
              "田中さんへ\n来週の　土曜日の　パーティーですが、時間が　かわりました。６時からでは　なくて、７時からに　なりました。場所は　おなじです。ケーキは　わたしが　買いますから、田中さんは　飲み物を　持って　きて　ください。\nよろしく　おねがいします。\n鈴木"),
            q("田中さんは　なにを　持って　いきますか。", ["ケーキ", "飲み物", "食べ物", "花"], 2,
              "Suzuki mua bánh, nên Tanaka mang đồ uống.",
              "田中さんへ\n来週の　土曜日の　パーティーですが、時間が　かわりました。６時からでは　なくて、７時からに　なりました。場所は　おなじです。ケーキは　わたしが　買いますから、田中さんは　飲み物を　持って　きて　ください。\nよろしく　おねがいします。\n鈴木"),
            q("わたしは　どうして　ジョギングを　はじめましたか。",
              ["友だちに　さそわれたから", "びょうきに　なったから", "テレビで　見たから", "会社の　きまりだから"], 1,
              "「友だちに　さそわれて」: được bạn rủ nên bắt đầu.",
              "わたしは　最近　ジョギングを　はじめました。まえは　あまり　うんどうを　しませんでしたが、友だちに　さそわれて、毎朝　３０分　走って　います。さいしょは　つかれましたが、今は　朝　走らないと　気持ちが　悪いです。体も　かるく　なりました。"),
            q("今、わたしは　どう　思って　いますか。",
              ["走るのは　つらい", "朝　走らないと　気持ちが　悪い", "もう　やめたい", "ひとりでは　走れない"], 2,
              "「朝　走らないと　気持ちが　悪いです」: không chạy buổi sáng thì thấy khó chịu.",
              "わたしは　最近　ジョギングを　はじめました。まえは　あまり　うんどうを　しませんでしたが、友だちに　さそわれて、毎朝　３０分　走って　います。さいしょは　つかれましたが、今は　朝　走らないと　気持ちが　悪いです。体も　かるく　なりました。"),
            q("体は　どう　なりましたか。", ["おもく　なった", "かるく　なった", "ちいさく　なった", "つよく　なった"], 2,
              "「体も　かるく　なりました」: cơ thể nhẹ nhõm hơn.",
              "わたしは　最近　ジョギングを　はじめました。まえは　あまり　うんどうを　しませんでしたが、友だちに　さそわれて、毎朝　３０分　走って　います。さいしょは　つかれましたが、今は　朝　走らないと　気持ちが　悪いです。体も　かるく　なりました。"),
        ],
        "listening": [
            listening([("F", "田中さん、会議の　資料は　できましたか。"), ("M", "はい、あとは　コピーを　するだけです。"), ("F", "じゃあ、３時までに　会議室に　持って　きて　ください。"), ("M", "わかりました。")],
                      "男の人は　このあと　何を　しますか。", ["資料を　作る", "コピーを　する", "会議室を　予約する", "部長に　電話する"], 2,
                      "Tài liệu đã xong, chỉ còn photo."),
            listening([("M", "先週　借りた　本を　返したいんですが。"), ("F", "返却は　あちらの　機械で　お願いします。"), ("M", "あ、はい。それから、新しい　本も　借りたいんですが。"), ("F", "じゃあ、カードを　見せて　ください。")],
                      "男の人は　最初に　何を　しますか。", ["カードを　見せる", "機械で　本を　返す", "新しい　本を　探す", "女の人に　電話する"], 2,
                      "Trước hết trả sách ở máy, sau đó mới mượn sách mới."),
            listening([("F", "週末、何を　しますか。"), ("M", "友だちと　山に　登る　つもりでしたが、天気が　悪そうなので、やめました。"), ("F", "じゃあ、うちに　いるんですか。"), ("M", "いいえ、映画を　見に　行く　ことに　しました。")],
                      "男の人は　週末　何を　しますか。", ["山に　登る", "うちに　いる", "映画を　見に　行く", "友だちを　呼ぶ"], 3,
                      "Bỏ kế hoạch leo núi và quyết định đi xem phim."),
            listening([("M", "この　電車は　空港へ　行きますか。"), ("F", "いいえ、これは　駅の　前までです。空港へ　行くのは　次の　電車です。"), ("M", "次は　何時ですか。"), ("F", "五分後に　来ます。")],
                      "空港へ　行く　電車は　いつ　来ますか。", ["すぐ　来る", "５分後", "１５分後", "もう　来ない"], 2,
                      "Tàu kế tiếp đến sau 5 phút."),
            listening([("F", "田中さんの　誕生日の　プレゼント、何が　いいと　思いますか。"), ("M", "田中さんは　本が　好きですから、本は　どうですか。"), ("F", "先月　本を　あげたんです。"), ("M", "じゃあ、かばんは　どうでしょう。"), ("F", "いいですね。そう　しましょう。")],
                      "二人は　何を　プレゼントしますか。", ["本", "かばん", "花", "時計"], 2,
                      "Tháng trước đã tặng sách nên chọn cặp."),
            listening([("M", "お先に　失礼します。")], None, ["お疲れ様でした。", "いただきます。", "はじめまして。", "ごめんください。"], 1,
                      "Đáp lại người về trước."),
            listening([("F", "どうぞ　座って　ください。")], None, ["ありがとうございます。失礼します。", "いってきます。", "お願いします。", "おめでとうございます。"], 1,
                      "Đáp lại lời mời ngồi."),
            listening([("M", "このあと、一緒に　食事に　行きませんか。")], None,
                      ["すみません、今日は　約束が　あるんです。", "はい、食事は　好きでした。", "いいえ、行きませんでした。", "食事は　おいしいです。"], 1,
                      "Từ chối lời mời một cách lịch sự."),
        ],
    },
}


def synth(text: str, speaker: int, speed: float) -> bytes:
    query = urllib.request.urlopen(urllib.request.Request(
        f"{ENGINE}/audio_query?" + urllib.parse.urlencode({"text": text, "speaker": speaker}), method="POST")).read()
    data = json.loads(query)
    data["speedScale"] = speed
    request = urllib.request.Request(f"{ENGINE}/synthesis?speaker={speaker}", json.dumps(data).encode(),
                                     {"Content-Type": "application/json"}, method="POST")
    return urllib.request.urlopen(request).read()


def join(parts: list[tuple[bytes, float]]) -> bytes:
    """Wave data followed by the silence (seconds) after each piece."""
    out = io.BytesIO()
    with wave.open(out, "wb") as target:
        for index, (chunk, pause) in enumerate(parts):
            with wave.open(io.BytesIO(chunk)) as source:
                if index == 0:
                    target.setparams(source.getparams())
                target.writeframes(source.readframes(source.getnframes()))
                target.writeframes(b"\x00\x00" * int(source.getframerate() * pause))
    return out.getvalue()


def record(item: dict, speed: float, path: Path) -> None:
    pieces: list[tuple[bytes, float]] = []
    for position, (speaker, text) in enumerate(item["script"]):
        last = position == len(item["script"]) - 1
        pieces.append((synth(text, VOICES[speaker], speed), PAUSE_ASK if last and item["ask"] else PAUSE_LINES))
    if item["ask"]:
        pieces.append((synth(item["ask"], VOICES["N"], speed), 0.5))
    path.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "wav", "-i", "pipe:0", "-af", "adelay=500:all=1", "-codec:a", "libmp3lame", "-q:a", "5",
                    str(path)], input=join(pieces), check=True)


def problem(number: int, questions: list[dict]) -> dict:
    return {"problemNumber": str(number), "questions": questions}


def main() -> None:
    for code, spec in CONTENT.items():
        path = EXAMS / f"{code}.json"
        exam = json.loads(path.read_text(encoding="utf-8"))
        exam["sections"] = [s for s in exam["sections"] if s["type"] in ("VOCABULARY", "GRAMMAR_READING")]
        for section in exam["sections"]:
            section["durationMinutes"] = spec["durations"][section["type"]]

        reading = []
        for number, item in enumerate(spec["reading"], 1):
            reading.append({"number": str(number), "prompt": item["prompt"], "passage": item["passage"], "explanation": item["explanation"],
                            "options": [{"key": str(i), "text": t} for i, t in enumerate(item["options"], 1)],
                            "correctAnswer": str(item["answer"])})
        exam["sections"].append({"type": "READING", "durationMinutes": spec["durations"]["READING"], "problems": [problem(1, reading)]})

        heard = []
        for number, item in enumerate(spec["listening"], 1):
            audio = AUDIO / code / f"l{number:02d}.mp3"
            record(item, spec["speed"], audio)
            lines = "\n".join(text for _, text in item["script"])
            heard.append({"number": str(number), "prompt": item["ask"] or "ただしい　へんじを　えらんで　ください。",
                          "audioUrl": f"/audio/jlpt/{code}/l{number:02d}.mp3",
                          "explanation": f"Lời thoại:\n{lines}\n{item['note']}",
                          "options": [{"key": str(i), "text": t} for i, t in enumerate(item["options"], 1)],
                          "correctAnswer": str(item["answer"])})
            print("recorded", audio.relative_to(ROOT), f"{audio.stat().st_size // 1024} KB")
        exam["sections"].append({"type": "LISTENING", "durationMinutes": spec["durations"]["LISTENING"], "problems": [problem(1, heard)]})
        path.write_text(json.dumps(exam, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print("updated", path.relative_to(ROOT))


if __name__ == "__main__":
    main()
