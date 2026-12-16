from dataclasses import dataclass
from datetime import date
from html import escape

from .catalog import DIFFICULTY_LABEL, TOPICS_BY_ID

CREAM, INK, MUTED, PURPLE, YELLOW, ORANGE = "#FFFEF5", "#2F173F", "#6D5B74", "#C095F1", "#FBB811", "#FA530F"
SAND, LINE, PURPLE_TINT, ORANGE_TINT, GREEN_TINT = "#F6F3E6", "#E8E3DD", "#EADCEF", "#FDE3D6", "#D9F2CF"
FONT = "-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif"
MONO = "'SF Mono',SFMono-Regular,Menlo,Consolas,'Roboto Mono',monospace"

DAYS_ID = ("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")
DAYS_SHORT = ("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
MONTHS_ID = ("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")
REPAIR_DEEP_LINK = "sipintar://streak-repair"
HOME_DEEP_LINK = "sipintar://home"
# Inline image names; emailer swaps src="cid:<name>" for a real Content-ID and attaches static/email/<name>.png.
LOGO, MASCOT_SLEEP = "sipintar-logo", "pintar-sleep"
MASCOT_HAPPY, MASCOT_THINK, MASCOT_FACE, MASCOT_HERO = "pintar-happy", "pintar-think", "pintar-face", "pintar-hero"
MAX_WRONG_SHOWN = 5

CATEGORY_REASON = {
    "streak": "pengingat streak",
    "quiz_result": "ringkasan hasil kuis",
    "weekly": "rekap mingguan",
}


@dataclass(frozen=True)
class Email:
    subject: str
    html: str
    text: str


def _img(name: str, alt: str, width: int, height: int, style: str = "") -> str:
    return (
        f'<img src="cid:{name}" alt="{escape(alt)}" width="{width}" height="{height}" '
        f'style="display:block;border:0;outline:none;text-decoration:none;width:{width}px;height:{height}px;{style}">'
    )


def _brand(logo: bool, label: str) -> str:
    mark = _img(LOGO, "Logo Si Pintar", 32, 32, "border-radius:50%;") if logo else f'<span style="color:{ORANGE};">&#9679;</span>'
    return (
        '<table role="presentation" width="100%" cellpadding="0" cellspacing="0"><tr>'
        '<td style="vertical-align:middle;"><table role="presentation" cellpadding="0" cellspacing="0"><tr>'
        f'<td style="padding-right:10px;vertical-align:middle;">{mark}</td>'
        f'<td style="vertical-align:middle;font-size:20px;font-weight:800;letter-spacing:-0.3px;color:{INK};">Si Pintar</td>'
        "</tr></table></td>"
        f'<td align="right" style="vertical-align:middle;font-size:11px;font-weight:700;letter-spacing:1.2px;text-transform:uppercase;color:{MUTED};">{escape(label)}</td>'
        "</tr></table>"
    )


def _layout(preheader: str, label: str, body: str, footer: str, *, logo: bool = True) -> str:
    return f"""<!doctype html>
<html lang="id"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="color-scheme" content="light"><title>Si Pintar</title></head>
<body style="margin:0;padding:0;background:{CREAM};">
<div style="display:none;max-height:0;overflow:hidden;opacity:0;">{escape(preheader)}</div>
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:{CREAM};">
<tr><td align="center" style="padding:28px 14px 36px 14px;">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:520px;font-family:{FONT};color:{INK};">
<tr><td style="padding:0 6px 16px 6px;">{_brand(logo, label)}</td></tr>
<tr><td style="background:#FFFFFF;border:2px solid {INK};border-radius:24px;padding:28px 24px 26px 24px;">{body}</td></tr>
<tr><td style="padding:18px 8px 0 8px;font-size:12px;line-height:18px;color:{MUTED};">{footer}</td></tr>
</table></td></tr></table></body></html>"""


def _eyebrow(text: str, color: str = MUTED) -> str:
    return f'<div style="font-size:11px;font-weight:700;letter-spacing:1.2px;text-transform:uppercase;color:{color};margin:0 0 8px 0;">{escape(text)}</div>'


def _h1(text: str) -> str:
    return f'<div style="font-size:26px;line-height:31px;font-weight:800;letter-spacing:-0.6px;color:{INK};margin:0 0 12px 0;">{text}</div>'


def _p(text: str, *, muted: bool = False, size: int = 16) -> str:
    color = MUTED if muted else INK
    return f'<p style="margin:0 0 14px 0;font-size:{size}px;line-height:{int(size * 1.5)}px;color:{color};">{text}</p>'


def _chip(text: str, bg: str = SAND, fg: str = INK) -> str:
    return (
        f'<span style="display:inline-block;background:{bg};color:{fg};border-radius:999px;padding:6px 12px;'
        f'font-size:13px;font-weight:700;margin:0 6px 6px 0;">{text}</span>'
    )


def _button(text: str, href: str) -> str:
    return (
        '<table role="presentation" cellpadding="0" cellspacing="0" style="margin:6px 0 4px 0;"><tr>'
        f'<td style="background:{INK};border-radius:999px;">'
        f'<a href="{escape(href)}" style="display:inline-block;padding:14px 26px;font-size:16px;font-weight:700;color:{CREAM};text-decoration:none;">{escape(text)} &rarr;</a>'
        "</td></tr></table>"
    )


def _app_hint() -> str:
    return f'<div style="font-size:12px;line-height:18px;color:{MUTED};margin-top:8px;">Tombol ini membuka aplikasi Si Pintar di ponselmu.</div>'


def _callout(html: str, bg: str = SAND) -> str:
    return f'<div style="background:{bg};border-radius:16px;padding:14px 16px;font-size:14px;line-height:21px;color:{INK};margin:4px 0 16px 0;">{html}</div>'


def _tiles(tiles: list[tuple[str, str, str]]) -> str:
    """Row of (value, label, background) tiles."""
    width = f"{100 // len(tiles)}%"
    cells = "".join(
        f'<td width="{width}" style="background:{bg};border-radius:18px;padding:14px 8px;text-align:center;vertical-align:top;">'
        f'<div style="font-size:24px;line-height:28px;font-weight:800;color:{INK};">{value}</div>'
        f'<div style="font-size:12px;line-height:16px;color:{INK};margin-top:4px;">{label}</div></td>'
        for value, label, bg in tiles
    )
    return f'<table role="presentation" width="100%" cellpadding="0" cellspacing="6" style="margin:0 0 12px 0;"><tr>{cells}</tr></table>'


def _hero(
    headline: str, caption: str, pose: str, alt: str, *, bg: str = INK, fg: str = CREAM, sub: str = "#D5D0D1",
    icon: str | None = "&#128293;", size: int = 34, extra: str = "",
) -> str:
    """Colored band with the 3D Pintar render on the right."""
    # Gmail drops position:absolute, so the mascot sits in its own cell; the fixed-size box crops it at the card edge.
    mascot = _img(pose, alt, 150, 150)
    icon_cell = f'<td style="padding-right:10px;vertical-align:middle;font-size:36px;line-height:40px;">{icon}</td>' if icon else ""
    return (
        f'<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:{bg};border-radius:20px;margin:0 0 20px 0;">'
        f'<tr><td style="padding:22px 4px 22px 20px;vertical-align:middle;">'
        f'<table role="presentation" cellpadding="0" cellspacing="0"><tr>{icon_cell}'
        f'<td style="vertical-align:middle;"><div style="font-size:{size}px;line-height:{size + 2}px;font-weight:800;letter-spacing:-1px;color:{fg};">{headline}</div>'
        f'<div style="font-size:14px;line-height:20px;color:{sub};margin-top:4px;">{caption}</div>{extra}</td>'
        "</tr></table></td>"
        '<td width="128" align="right" style="width:128px;padding:0;vertical-align:bottom;">'
        f'<div style="width:128px;height:116px;overflow:hidden;border-radius:0 0 20px 0;">{mascot}</div></td>'
        "</tr></table>"
    )


def _streak_hero(headline: str, caption: str, size: int, pose: str = MASCOT_SLEEP) -> str:
    alt = "Pintar menunggumu belajar" if pose == MASCOT_SLEEP else "Pintar siap belajar bareng"
    return _hero(headline, caption, pose, alt, size=size)


def format_date_id(d: date) -> str:
    return f"{DAYS_ID[d.weekday()]}, {d.day} {MONTHS_ID[d.month - 1]}"


def _footer(unsubscribe_url: str | None, category: str | None) -> tuple[str, str]:
    if not unsubscribe_url:
        return "Email ini dikirim otomatis oleh Si Pintar.", "Email ini dikirim otomatis oleh Si Pintar."
    reason = CATEGORY_REASON[category]
    html = (
        f"Kamu menerima email ini karena {reason} aktif di akun Si Pintar kamu. "
        f'<a href="{escape(unsubscribe_url)}" style="color:{MUTED};text-decoration:underline;">Berhenti menerima {reason}</a>.'
    )
    text = f"Kamu menerima email ini karena {reason} aktif di akun Si Pintar kamu.\nBerhenti menerima {reason}: {unsubscribe_url}"
    return html, text


def otp_email(name: str, code: str) -> Email:
    digits = "".join(
        f'<td data-digit="{d}" style="width:52px;height:64px;border:2px solid {INK};border-radius:14px;background:{CREAM};'
        f'text-align:center;vertical-align:middle;font-family:{MONO};font-size:32px;font-weight:800;color:{INK};">{d}</td>'
        f'<td style="width:8px;"></td>'
        for d in code
    )
    never = "Si Pintar tidak pernah meminta kode ini lewat chat, telepon, atau DM."
    body = (
        _hero(f"Hai {escape(name)}!", "Kode masukmu sudah siap", MASCOT_FACE, "Pintar menyapamu",
              bg=PURPLE_TINT, fg=INK, sub=MUTED, icon=None, size=28)
        + _p("Ketik kode ini di aplikasi Si Pintar untuk masuk.", muted=True, size=15)
        + f'<table role="presentation" cellpadding="0" cellspacing="0" style="margin:6px 0 14px 0;"><tr>{digits}</tr></table>'
        + f'<div style="margin:0 0 18px 0;">{_chip("&#9201; Berlaku 10 menit")}{_chip("Sekali pakai")}</div>'
        + f'<div style="font-size:13px;color:{MUTED};margin:0 0 18px 0;">Mau salin? <span style="font-family:{MONO};font-weight:700;color:{INK};letter-spacing:2px;">{escape(code)}</span></div>'
        + _callout(
            "<b>Bukan kamu yang minta?</b> Abaikan saja email ini. Tanpa kode ini tidak ada yang bisa masuk ke akunmu.<br>"
            f'<span style="color:{MUTED};">{never}</span>'
        )
    )
    footer_html, footer_text = _footer(None, None)
    text = (
        f"Hai {name},\n\nIni kode untuk masuk ke Si Pintar: {code}\n\n"
        "Kodenya berlaku 10 menit dan hanya bisa dipakai sekali.\n"
        f"Kalau kamu tidak merasa meminta kode ini, abaikan saja email ini. Akunmu tetap aman.\n{never}\n\n" + footer_text
    )
    return Email(f"{code} adalah kode masuk Si Pintar kamu", _layout(f"Kode masuk kamu: {code}", "Kode masuk", body, footer_html), text)


def streak_reminder_email(name: str, streak: int, freezes: int, goal: int, unsubscribe_url: str, due_cards: int = 0) -> Email:
    if streak == 0:
        subject = "Sudah sempat belajar hari ini?"
        lines = [
            "Hari ini belum ada XP yang masuk. Tidak apa-apa, belum terlambat kok.",
            f"Satu pertanyaan di chat atau satu kuis singkat sudah cukup untuk memulai streak baru. Target harianmu {goal} XP.",
        ]
        hero = _streak_hero("Streak baru", "bisa dimulai hari ini", 28, MASCOT_HAPPY)
        tiles = ""
    else:
        subject = f"Jangan putus streak {streak} hari kamu"
        lines = [
            f"Kamu sudah belajar {streak} hari berturut-turut. Sayang kalau berhenti di sini.",
            "Hari ini belum ada XP yang masuk. Cukup satu pertanyaan atau satu kuis untuk menjaga streak tetap menyala.",
        ]
        if freezes:
            lines.append(f"Kamu masih punya {freezes} streak freeze, tapi lebih seru kalau tidak perlu dipakai.")
        hero = _streak_hero(f"{streak} hari", "streak kamu masih menyala", 34)
        tiles = _tiles([(str(freezes), "Streak freeze", PURPLE_TINT), (str(due_cards), "Kartu ulang", YELLOW), (f"{goal} XP", "Target harian", ORANGE_TINT)])
    if due_cards > 0:
        lines.append(f"Ada {due_cards} kartu Ulang berkala yang menunggu hari ini. Mengulangnya juga dihitung untuk streak.")

    body = hero + _p(f"Hai {escape(name)},") + _p(escape(lines[0])) + tiles + "".join(_p(escape(l)) for l in lines[1:])
    body += _button("Lanjut belajar", HOME_DEEP_LINK) + _app_hint()
    footer_html, footer_text = _footer(unsubscribe_url, "streak")
    text = f"Hai {name},\n\n" + "\n\n".join(lines) + f"\n\nLanjut belajar: {HOME_DEEP_LINK}\n\n" + footer_text
    return Email(subject, _layout(lines[0], "Pengingat", body, footer_html), text)


def _score_tone(score: int) -> tuple[str, str, str]:
    if score >= 80:
        return "high", GREEN_TINT, MASCOT_HAPPY
    if score >= 60:
        return "mid", YELLOW, MASCOT_HERO
    return "low", ORANGE_TINT, MASCOT_THINK


def quiz_result_email(
    name: str, topic_id: str, difficulty: str, correct: int, total: int, score: int, xp: int,
    questions: list[dict], answers: list[int], unsubscribe_url: str,
) -> Email:
    topic = TOPICS_BY_ID[topic_id]["name"]
    level = DIFFICULTY_LABEL[difficulty]
    subject = f"Hasil kuis {topic}: nilai {score}"
    wrong = [(q, a) for q, a in zip(questions, answers) if a != q["answer_index"]]

    if not wrong:
        verdict = "Semua jawabanmu benar. Mantap, pertahankan!"
    elif score >= 80:
        verdict = "Hasil yang bagus. Tinggal sedikit lagi menuju sempurna."
    elif score >= 50:
        verdict = "Sudah setengah jalan. Coba pelajari lagi soal yang masih keliru di bawah ini."
    else:
        verdict = "Belum maksimal, dan itu wajar. Pembahasan di bawah bisa bantu kamu memahami bagian yang terlewat."

    tone, tone_bg, pose = _score_tone(score)
    score_block = (
        f'<table role="presentation" width="100%" cellpadding="0" cellspacing="0" data-tone="{tone}" '
        f'style="background:{tone_bg};border-radius:20px;margin:4px 0 12px 0;"><tr>'
        f'<td style="padding:18px 20px;vertical-align:middle;"><div style="font-size:12px;font-weight:700;letter-spacing:1px;text-transform:uppercase;color:{INK};">Nilai</div>'
        f'<div style="font-size:48px;line-height:52px;font-weight:800;letter-spacing:-1.5px;color:{INK};">{score}</div></td>'
        f'<td style="padding:18px 0;vertical-align:middle;font-size:15px;line-height:24px;color:{INK};">'
        f"<b>{correct}/{total}</b> benar<br><b>+{xp}</b> XP</td>"
        '<td width="112" align="right" style="width:112px;padding:0;vertical-align:bottom;">'
        f'<div style="width:112px;height:104px;overflow:hidden;border-radius:0 0 20px 0;">{_img(pose, "Pintar", 130, 130)}</div></td></tr></table>'
    )
    body = (
        _eyebrow(f"{topic} · tingkat {level}")
        + _h1(f"Kuis selesai, {escape(name)}!")
        + score_block
        + _p(escape(verdict))
    )
    text_parts = [
        f"Hai {name},", f"Ini ringkasan kuis {topic} tingkat {level} yang baru kamu selesaikan.",
        f"Nilai: {score}\nBenar: {correct}/{total}\nXP: +{xp}", verdict,
    ]

    if wrong:
        body += f'<div style="font-size:17px;font-weight:800;margin:22px 0 10px 0;">Pembahasan soal yang keliru</div>'
        text_parts.append("Pembahasan soal yang keliru:")
        for n, (q, a) in enumerate(wrong):
            mine_text = q["options"][a] if 0 <= a < 4 else "Dilewati"
            right = q["options"][q["answer_index"]]
            text_parts.append(
                f"Soal {q['index'] + 1}: {q['question']}\nJawabanmu: {mine_text}\nJawaban benar: {right}\n{q['explanation']}"
            )
            if n >= MAX_WRONG_SHOWN:
                continue
            mine = escape(q["options"][a]) if 0 <= a < 4 else "<i>Dilewati</i>"
            body += (
                f'<div data-wrong="1" style="border:2px solid {LINE};border-radius:20px;padding:16px 18px;margin:0 0 10px 0;">'
                f'<div style="font-size:12px;font-weight:700;color:{MUTED};margin-bottom:6px;">Soal {q["index"] + 1}</div>'
                f'<div style="font-size:15px;line-height:22px;font-weight:600;margin-bottom:10px;">{escape(q["question"])}</div>'
                f'<div style="font-size:14px;line-height:21px;color:{ORANGE};">&#10007; Jawabanmu: {mine}</div>'
                f'<div style="font-size:14px;line-height:21px;color:{INK};font-weight:700;margin-bottom:8px;">&#10003; Jawaban benar: {escape(right)}</div>'
                f'<div style="font-size:14px;line-height:21px;color:{MUTED};">{escape(q["explanation"])}</div></div>'
            )
        if len(wrong) > MAX_WRONG_SHOWN:
            body += _p(f"{len(wrong) - MAX_WRONG_SHOWN} soal lainnya bisa kamu lihat di Riwayat kuis di aplikasi.", muted=True, size=14)

    footer_html, footer_text = _footer(unsubscribe_url, "quiz_result")
    text_parts.append(footer_text)
    return Email(subject, _layout(f"Nilai {score}, {correct} dari {total} benar.", "Hasil kuis", body, footer_html), "\n\n".join(text_parts))


def _day_bars(days: list[int]) -> str:
    peak = max(days) or 1
    cells = ""
    for i, xp in enumerate(days):
        height = max(4, round(64 * xp / peak)) if xp else 4
        color = INK if xp == max(days) and xp else (PURPLE if xp else LINE)
        cells += (
            f'<td align="center" style="vertical-align:bottom;padding:0 3px;">'
            f'<div data-bar="{xp}" style="width:100%;max-width:34px;height:{height}px;background:{color};border-radius:8px;"></div>'
            f'<div style="font-size:11px;color:{MUTED};margin-top:6px;">{DAYS_SHORT[i]}</div></td>'
        )
    return (
        f'<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="height:90px;margin:6px 0 10px 0;">'
        f"<tr>{cells}</tr></table>"
    )


def weekly_recap_email(
    name: str, week_xp: int, streak: int, quizzes: int, rank: int | None, unsubscribe_url: str, days: list[int] | None = None,
) -> Email:
    if week_xp == 0:
        opener = "Minggu ini kamu belum sempat belajar di Si Pintar. Minggu depan bisa jadi awal yang baru, mulai saja dari satu pertanyaan kecil."
    else:
        opener = f"Minggu ini kamu mengumpulkan {week_xp} XP. Ini rangkumannya."
    rank_text = f"Kamu ada di peringkat {rank} papan peringkat minggu ini." if rank else "Kamu belum masuk papan peringkat minggu ini."

    chart = ""
    if days and any(days):
        best = max(range(7), key=lambda i: days[i])
        chart = (
            _day_bars(days)
            + f'<div style="font-size:13px;color:{MUTED};margin:0 0 16px 0;">Hari terbaik: {DAYS_ID[best]}, {days[best]} XP</div>'
        )
    closing = "Papan peringkat direset Senin pukul 00.00 WIB. Semoga minggu depan makin lancar!"
    body = (
        _hero(f"{week_xp} XP", f"minggu ini, {escape(name)}", MASCOT_HERO, "Pintar bangga padamu",
              bg=YELLOW, fg=INK, sub=INK, icon="&#11088;", size=34)
        + _p(escape(opener))
        + _tiles([(str(week_xp), "XP minggu ini", YELLOW), (f"{streak} hari", "Streak", ORANGE_TINT), (str(quizzes), "Kuis", PURPLE_TINT)])
        + chart
        + _callout(escape(rank_text))
        + _p(escape(closing), muted=True, size=14)
    )
    footer_html, footer_text = _footer(unsubscribe_url, "weekly")
    text = (
        f"Hai {name},\n\n{opener}\n\nXP minggu ini: {week_xp}\nStreak: {streak} hari\nKuis selesai: {quizzes}\n\n"
        f"{rank_text}\n\n{closing}\n\n{footer_text}"
    )
    return Email("Rekap belajarmu minggu ini", _layout(opener, "Rekap mingguan", body, footer_html), text)


def unsubscribe_page(ok: bool, category: str | None = None) -> str:
    if ok:
        title = "Beres, sudah berhenti."
        msg = f"Kamu tidak akan menerima {CATEGORY_REASON[category]} lagi. Kalau berubah pikiran, aktifkan kembali dari menu Pengaturan di aplikasi Si Pintar."
    else:
        title = "Tautan tidak valid"
        msg = "Tautan ini tidak bisa diproses. Kamu tetap bisa mengatur email dari menu Pengaturan di aplikasi Si Pintar."
    body = _h1(escape(title)) + _p(escape(msg))
    # Served as a web page, where cid: images cannot resolve.
    return _layout(title, "Email", body, "Si Pintar", logo=False)


def streak_repair_email(name: str, lost: int, unsubscribe_url: str) -> Email:
    subject = f"Streak {lost} harimu bisa dipulihkan hari ini"
    lines = [
        f"Streak {lost} hari kamu sempat putus. Kabar baiknya, masih bisa diselamatkan.",
        f"Selesaikan 2 kuis hari ini dan streak kamu kembali jadi {lost + 1} hari. Kesempatan ini hanya berlaku sampai tengah malam.",
    ]
    hero = _hero(
        f"{lost} hari", "streak yang putus", MASCOT_THINK, "Pintar memikirkan streakmu", bg=ORANGE, sub=CREAM,
        extra=f'<div style="margin-top:10px;">{_chip("0/2 kuis", bg=CREAM)}{_chip("sampai pukul 23.59", bg=CREAM)}</div>',
    )
    body = (
        _eyebrow("Pulihkan streak", ORANGE)
        + _h1(f"Masih bisa diselamatkan, {escape(name)}")
        + hero
        + "".join(_p(escape(l)) for l in lines)
        + _button("Pulihkan streak", REPAIR_DEEP_LINK)
        + _app_hint()
    )
    footer_html, footer_text = _footer(unsubscribe_url, "streak")
    text = f"Hai {name},\n\n" + "\n\n".join(lines) + f"\n\nBuka di aplikasi: {REPAIR_DEEP_LINK}\n\n" + footer_text
    return Email(subject, _layout(lines[0], "Pengingat", body, footer_html), text)


def vacation_ending_email(name: str, back_on: date, streak: int, unsubscribe_url: str) -> Email:
    subject = "Besok hari terakhir Mode Libur"
    lines = [
        "Semoga liburnya menyenangkan. Besok adalah hari terakhir Mode Libur kamu.",
        f"Mulai {format_date_id(back_on)}, streak kembali dihitung seperti biasa."
        + (f" Streak {streak} hari kamu aman dan siap dilanjutkan." if streak else ""),
        "Satu pertanyaan atau satu kuis singkat sudah cukup untuk memulai lagi.",
    ]
    calendar = (
        '<table role="presentation" cellpadding="0" cellspacing="0" style="margin:4px 0 18px 0;"><tr>'
        f'<td style="width:84px;border:2px solid {INK};border-radius:18px;overflow:hidden;text-align:center;">'
        f'<div style="background:{PURPLE};font-size:12px;font-weight:700;color:{INK};padding:6px 0;border-radius:16px 16px 0 0;">{MONTHS_ID[back_on.month - 1]}</div>'
        f'<div style="font-size:34px;line-height:40px;font-weight:800;color:{INK};padding:4px 0 0 0;">{back_on.day}</div>'
        f'<div style="font-size:12px;color:{MUTED};padding:0 0 8px 0;">{DAYS_ID[back_on.weekday()]}</div></td>'
        f'<td style="padding-left:16px;vertical-align:middle;font-size:15px;line-height:22px;color:{INK};">Streak kembali dihitung mulai hari ini.'
        + (f'<br><span style="color:{MUTED};">Streak {streak} hari menunggumu.</span>' if streak else "")
        + "</td></tr></table>"
    )
    body = (
        _hero("Libur hampir usai", f"Sampai jumpa lagi, {escape(name)}", MASCOT_HAPPY, "Pintar menyambutmu kembali",
              bg=PURPLE_TINT, fg=INK, sub=MUTED, icon="&#127958;", size=26)
        + calendar
        + "".join(_p(escape(l)) for l in lines)
        + _button("Lanjut belajar", HOME_DEEP_LINK)
        + _app_hint()
    )
    footer_html, footer_text = _footer(unsubscribe_url, "streak")
    text = f"Hai {name},\n\n" + "\n\n".join(lines) + "\n\nSampai ketemu lagi!\n\n" + footer_text
    return Email(subject, _layout(lines[0], "Pengingat", body, footer_html), text)


def rank_drop_email(name: str, topic: str, current: str, to: str, days: int, score: int, unsubscribe_url: str) -> Email:
    when = "besok" if days == 1 else f"dalam {days} hari"
    subject = f"Pangkat {topic} turun ke {to} {when}"
    lines = [
        f"Sudah beberapa hari kamu belum berlatih {topic}, jadi pangkat {current} kamu mulai memudar.",
        f"Satu kuis {topic} cukup untuk menahannya. Begitu kamu berlatih lagi, pangkatmu berhenti turun.",
    ]
    hero = _hero(
        f"{escape(current)} &rarr; {escape(to)}", f"{escape(topic)}, {when}", MASCOT_THINK, "Pintar mengingatkanmu",
        icon="&#9203;", size=28,
    )
    body = (
        _eyebrow("Pangkatku")
        + hero
        + _p(f"Hai {escape(name)},")
        + "".join(_p(escape(l)) for l in lines)
        + _tiles([(str(score), "Skor sekarang", PURPLE_TINT), (escape(current), "Pangkat", YELLOW), (when.capitalize(), "Sebelum turun", ORANGE_TINT)])
        + _button("Latihan sekarang", HOME_DEEP_LINK)
        + _app_hint()
    )
    footer_html, footer_text = _footer(unsubscribe_url, "streak")
    text = f"Hai {name},\n\n" + "\n\n".join(lines) + f"\n\nLatihan sekarang: {HOME_DEEP_LINK}\n\n" + footer_text
    return Email(subject, _layout(lines[0], "Pangkatku", body, footer_html), text)
