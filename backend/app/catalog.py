TOPICS = [
    {"id": "pemrograman", "name": "Pemrograman", "description": "Logika, algoritma, OOP, dan bahasa pemrograman.", "emoji": "💻"},
    {"id": "basis-data", "name": "Basis Data", "description": "Model relasional, SQL, normalisasi, dan transaksi.", "emoji": "🗄️"},
    {"id": "jaringan-komputer", "name": "Jaringan Komputer", "description": "Model OSI, TCP/IP, routing, dan keamanan jaringan.", "emoji": "🌐"},
    {"id": "sistem-informasi", "name": "Sistem Informasi", "description": "Analisis kebutuhan, perancangan sistem, ERP, dan tata kelola TI.", "emoji": "📊"},
    {"id": "struktur-data", "name": "Struktur Data", "description": "Array, linked list, stack, queue, tree, graph, dan kompleksitas.", "emoji": "🌳"},
    {"id": "kecerdasan-buatan", "name": "Kecerdasan Buatan", "description": "Pencarian, machine learning, jaringan saraf, dan etika AI.", "emoji": "🤖"},
]
TOPIC_IDS = [t["id"] for t in TOPICS]
TOPICS_BY_ID = {t["id"]: t for t in TOPICS}

BADGES = [
    {"id": "first_question", "title": "Rasa Ingin Tahu", "description": "Mengajukan pertanyaan pertama", "emoji": "💬"},
    {"id": "first_quiz", "title": "Kuis Perdana", "description": "Menyelesaikan kuis pertama", "emoji": "📝"},
    {"id": "perfect_score", "title": "Nilai Sempurna", "description": "Menjawab semua soal kuis dengan benar", "emoji": "💯"},
    {"id": "hard_mode", "title": "Tak Gentar", "description": "Lulus kuis tingkat sulit dengan nilai 80 ke atas", "emoji": "🏔️"},
    {"id": "streak_3", "title": "Mulai Konsisten", "description": "Belajar 3 hari berturut-turut", "emoji": "✨"},
    {"id": "streak_7", "title": "Seminggu Penuh", "description": "Belajar 7 hari berturut-turut", "emoji": "🔥"},
    {"id": "streak_30", "title": "Sebulan Tanpa Libur", "description": "Belajar 30 hari berturut-turut", "emoji": "🏆"},
    {"id": "xp_500", "title": "500 XP", "description": "Mengumpulkan total 500 XP", "emoji": "⭐"},
    {"id": "xp_1000", "title": "1000 XP", "description": "Mengumpulkan total 1000 XP", "emoji": "🌟"},
    {"id": "explorer", "title": "Penjelajah", "description": "Belajar di keenam topik", "emoji": "🧭"},
]
BADGES_BY_ID = {b["id"]: b for b in BADGES}

QUEST_IDS = ("earn_xp", "finish_quiz", "ask_questions")
ASK_QUESTIONS_TARGET = 3

DIFFICULTY_MULTIPLIER = {"easy": 1.0, "medium": 1.5, "hard": 2.0}
DIFFICULTY_LABEL = {"easy": "mudah", "medium": "sedang", "hard": "sulit"}
