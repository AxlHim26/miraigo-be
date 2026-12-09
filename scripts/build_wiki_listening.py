"""Adds listening questions to the N1-N3 mock exams.

The audio is a VOICEVOX voice reading an excerpt of a Japanese Wikipedia article
(CC BY-SA 4.0, https://creativecommons.org/licenses/by-sa/4.0/); the excerpt and
its source line are in the explanation shown after the exam. Questions are
original and unreviewed. Voice credit: VOICEVOX:四国めたん / 春日部つむぎ / 玄野武宏.

Needs the VOICEVOX engine on :50021 and ffmpeg.
Run from the repository root:  python3 scripts/build_wiki_listening.py
"""
import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_reading_listening import AUDIO, EXAMS, ROOT, problem, record  # noqa: E402

# key -> article title, revision id, excerpt (copied unchanged from that revision)
SOURCES = {
    "shichi": {
        "title": "七五三",
        "rev": 111336002,
        "text": "明治改暦以降は新暦の11月15日に行われるようになった。現在では11月15日にこだわらずに、11月中のいずれかの土・日・祝日に行なうことも多くなっている。\n北海道などの寒冷地では11月15日前後の時期は寒くなっていることから、1か月早めて10月15日に行う場合が多い。"
    },
    "shichi2": {
        "title": "七五三",
        "rev": 111336002,
        "text": "七五三（しちごさん）とは、7歳、5歳、3歳の子どもの成長を祝う日本の年中行事であり、神社・寺などで「七五三詣」を行い、報告、感謝、祈願を行う奉告祭。"
    },
    "onsen": {
        "title": "温泉",
        "rev": 110508302,
        "text": "日本では温泉法によって25度となっている。他国では、南アフリカでは25度、アメリカ合衆国では華氏70度（摂氏21.1度に相当）、イギリス・フランス・ドイツでは20度が基準である。"
    },
    "tsuyu": {
        "title": "梅雨",
        "rev": 112032534,
        "text": "気候学的な季節変化を世界と比較したとき、東アジアでは春夏秋冬に梅雨を加えた五季、また日本に限るとさらに秋雨を加えた六季の変化がはっきりと表れる。"
    },
    "conv": {
        "title": "コンビニエンスストア",
        "rev": 110044404,
        "text": "アメリカのコンビニでは客が軽食を購入した場合、自動車に戻って車内で食べるのが標準的な利用法なので、日本とは異なり、イートイン形式の店はほとんど無い。"
    },
    "haiku": {
        "title": "俳句",
        "rev": 111389635,
        "text": "また、俳句結社の活動は句会での俳句の創作や相互批評を中心にしているが、これは連句（俳諧の連歌）における創作の形式が継承されたものである。"
    },
    "basho": {
        "title": "俳句",
        "rev": 111389635,
        "text": "17世紀に松尾芭蕉が出ると発句（最初の句）の独立性の強い芸術性の高い句風（蕉風）が確立され、後世の俳句に影響を与えた。"
    },
    "chaji": {
        "title": "茶道",
        "rev": 112067830,
        "text": "茶事では「喫茶のみで成り立つものでなく」、必ず食事（懐石）を伴う事を特徴とする。懐石は「一時の空腹をしのぐための」料理という位置づけで、「元来は簡素な素人料理で」、今日でも本膳料理よりも簡素である。"
    },
    "nyubai": {
        "title": "梅雨",
        "rev": 112032534,
        "text": "梅雨の時期が始まることを梅雨入りや入梅（にゅうばい）といい、社会通念上・気象学上は春の終わりであるとともに夏の始まり（初夏）とされる。なお、日本の雑節の1つに入梅（6月11日頃）があり、暦の上ではこの日を入梅とするが、これは水を必要とする田植えの時期の目安とされている。"
    }
}


def spoken(text):
    """What the voice reads: the excerpt without the bracketed readings and notes."""
    return re.sub(r"（[^）]*）", "", text)


def item(key, voice, ask, correct, wrong, position, note):
    options = list(wrong)
    options.insert(position - 1, correct)
    s = SOURCES[key]
    return {
        "script": [("N", "問題です。"), (voice, spoken(s["text"]))],
        "ask": ask, "options": options, "answer": position,
        "source": f"（出典：Wikipedia「{s['title']}」https://ja.wikipedia.org/?oldid={s['rev']} CC BY-SA 4.0）",
        "text": s["text"], "note": note,
    }


CONTENT = {
    "N3-MOCK-1": {"speed": 0.95, "items": [
        item("shichi", "F", "北海道などで10月15日に行う場合が多いのは、なぜですか。",
             "11月15日ごろは寒くなっているから", ["休みの人が多いから", "収穫がまだ終わらないから", "神社が混むから"], 1,
             "「寒冷地では11月15日前後の時期は寒くなっていることから、1か月早めて10月15日に行う」。"),
        item("shichi2", "M", "七五三は、何歳の子どもを祝う行事ですか。",
             "3歳と5歳と7歳", ["2歳と4歳と6歳", "5歳と7歳と9歳", "3歳だけ"], 3, "「7歳、5歳、3歳の子どもの成長を祝う」。"),
        item("onsen", "F", "日本では、温泉とする水の温度の基準は何度ですか。",
             "25度", ["20度", "21度", "70度"], 2, "「日本では温泉法によって25度となっている」。20度はイギリス・フランス・ドイツ。"),
    ]},
    "N2-MOCK-1": {"speed": 1.0, "items": [
        item("tsuyu", "M", "日本に限ると、季節の変化は何季といえますか。",
             "六季", ["四季", "五季", "七季"], 3, "「日本に限るとさらに秋雨を加えた六季」。五季は東アジア全体。"),
        item("conv", "F", "アメリカのコンビニにイートインの店がほとんどないのは、なぜですか。",
             "客は車に戻って車内で食べるのが普通だから", ["法律で禁止されているから", "店が小さすぎるから", "軽食を売っていないから"], 1,
             "「自動車に戻って車内で食べるのが標準的な利用法なので…イートイン形式の店はほとんど無い」。"),
        item("haiku", "M", "句会での創作や相互批評は、何の形式を受け継いだものですか。",
             "連句の創作の形式", ["和歌の形式", "小説の書き方", "漢詩の形式"], 1, "「連句（俳諧の連歌）における創作の形式が継承された」。"),
    ]},
    "N1-MOCK-1": {"speed": 1.05, "items": [
        item("basho", "F", "松尾芭蕉の句風の特徴は、何ですか。",
             "発句の独立性が強く、芸術性が高い", ["遊戯性が高く、俗語が多い", "季語を使わない", "貴族の雅語だけを使う"], 2,
             "「発句の独立性の強い芸術性の高い句風（蕉風）が確立された」。"),
        item("chaji", "M", "茶事の特徴は、何ですか。",
             "必ず食事（懐石）を伴う", ["喫茶だけで成り立つ", "弁当だけを出す", "客が一人だけである"], 4,
             "「喫茶のみで成り立つものでなく、必ず食事（懐石）を伴う事を特徴とする」。"),
        item("nyubai", "F", "暦の上の入梅は、何の目安とされていますか。",
             "田植えの時期", ["梅の収穫", "台風の到来", "夏休みの始まり"], 2,
             "「暦の上ではこの日を入梅とするが、これは…田植えの時期の目安とされている」。"),
    ]},
}


def main():
    for code, spec in CONTENT.items():
        path = EXAMS / f"{code}.json"
        exam = json.loads(path.read_text(encoding="utf-8"))
        exam["sections"] = [s for s in exam["sections"] if s["type"] != "LISTENING"]
        heard = []
        for number, it in enumerate(spec["items"], 1):
            audio = AUDIO / code / f"l{number:02d}.mp3"
            record(it, spec["speed"], audio)
            heard.append({
                "number": str(number), "prompt": it["ask"],
                "audioUrl": f"/audio/jlpt/{code}/l{number:02d}.mp3",
                "explanation": f"Lời thoại:\n{it['text']}\n{it['source']}\n{it['note']}",
                "options": [{"key": str(i), "text": t} for i, t in enumerate(it["options"], 1)],
                "correctAnswer": str(it["answer"]),
            })
            print("recorded", audio.relative_to(ROOT), f"{audio.stat().st_size // 1024} KB")
        exam["sections"].append({"type": "LISTENING", "durationMinutes": 30, "problems": [problem(1, heard)]})
        path.write_text(json.dumps(exam, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print("updated", path.relative_to(ROOT))


if __name__ == "__main__":
    main()
