package com.mersad.gold.data

/**
 * تعريف قاعدة البيانات المحلية (SQLite). المبالغ تُخزَّن كنص للحفاظ على دقة BigDecimal.
 */
object Schema {
    const val DB_NAME = "mersad_gold.db"
    const val DB_VERSION = 2

    /**
     * أسماء جداول التطبيق مستخرجة من تعريفات DDL نفسها.
     * أي جدول جديد يضاف إلى DDL يدخل تلقائيًا في عملية حذف البيانات.
     * الفهارس لا تدخل في القائمة لأنها ليست جداول بيانات.
     */
    val TABLE_NAMES: List<String> by lazy {
        val pattern = Regex(
            """(?i)^\s*CREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?[`"]?([A-Za-z_][A-Za-z0-9_]*)"""
        )
        DDL.mapNotNull { statement -> pattern.find(statement)?.groupValues?.get(1) }.distinct()
    }

    val DDL: List<String> = listOf(
        """CREATE TABLE merchants (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            phone TEXT,
            notes TEXT,
            created_at TEXT NOT NULL
        )""",
        """CREATE TABLE invoices (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            merchant_id INTEGER,
            merchant_name TEXT,
            invoice_number TEXT,
            issued_at TEXT,
            work_type TEXT,
            region TEXT,
            design_complexity TEXT,
            image_path TEXT,
            raw_text TEXT,
            total_before_discount TEXT,
            total_due TEXT,
            declared_wm_total TEXT,
            declared_wm_per_gram TEXT,
            completeness TEXT,
            notes TEXT,
            created_at TEXT NOT NULL,
            updated_at TEXT NOT NULL,
            FOREIGN KEY (merchant_id) REFERENCES merchants(id) ON DELETE SET NULL
        )""",
        """CREATE TABLE invoice_items (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            invoice_id INTEGER NOT NULL,
            description TEXT,
            karat INTEGER,
            pieces INTEGER,
            gross_weight TEXT,
            stone_weight TEXT,
            net_weight TEXT,
            declared_wm_total TEXT,
            declared_wm_per_gram TEXT,
            FOREIGN KEY (invoice_id) REFERENCES invoices(id) ON DELETE CASCADE
        )""",
        """CREATE TABLE extracted_invoice_fields (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            invoice_id INTEGER NOT NULL,
            field_key TEXT NOT NULL,
            label TEXT,
            value TEXT,
            raw_line TEXT,
            confidence REAL,
            needs_review INTEGER DEFAULT 1,
            corrected_value TEXT,
            confirmed INTEGER DEFAULT 0,
            FOREIGN KEY (invoice_id) REFERENCES invoices(id) ON DELETE CASCADE
        )""",
        """CREATE TABLE invoice_adjustments (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            invoice_id INTEGER NOT NULL,
            type TEXT NOT NULL,
            label TEXT,
            amount TEXT NOT NULL,
            known INTEGER DEFAULT 1,
            FOREIGN KEY (invoice_id) REFERENCES invoices(id) ON DELETE CASCADE
        )""",
        """CREATE TABLE gold_reference_prices (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            karat INTEGER NOT NULL,
            price_per_gram TEXT NOT NULL,
            price_date TEXT NOT NULL,
            price_time TEXT NOT NULL,
            source TEXT,
            source_updated_at TEXT,
            reliability TEXT,
            notes TEXT,
            created_at TEXT NOT NULL
        )""",
        """CREATE TABLE workmanship_calculations (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            invoice_id INTEGER NOT NULL,
            reference_id INTEGER,
            net_weight_total TEXT,
            gold_value TEXT,
            declared_wm TEXT,
            inferred_wm TEXT,
            inferred_label TEXT,
            wm_per_gram TEXT,
            ratio_to_gold TEXT,
            ratio_to_invoice TEXT,
            diff_declared_inferred TEXT,
            total_cost TEXT,
            total_cost_per_gram TEXT,
            completeness TEXT,
            definitive INTEGER,
            issues_json TEXT,
            computed_at TEXT NOT NULL,
            FOREIGN KEY (invoice_id) REFERENCES invoices(id) ON DELETE CASCADE
        )""",
        """CREATE TABLE local_market_comparisons (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            invoice_id INTEGER NOT NULL,
            calc_id INTEGER,
            avg_wm TEXT,
            min_wm TEXT,
            max_wm TEXT,
            sample_count INTEGER,
            region TEXT,
            last_updated TEXT,
            diff_from_avg TEXT,
            verdict TEXT,
            available INTEGER,
            created_at TEXT NOT NULL,
            FOREIGN KEY (invoice_id) REFERENCES invoices(id) ON DELETE CASCADE
        )""",
        """CREATE TABLE transactions (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            invoice_id INTEGER NOT NULL,
            kind TEXT NOT NULL,
            occurred_at TEXT NOT NULL,
            total_amount TEXT,
            notes TEXT,
            FOREIGN KEY (invoice_id) REFERENCES invoices(id) ON DELETE CASCADE
        )""",
        """CREATE TABLE deal_passports (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            invoice_id INTEGER NOT NULL,
            calc_id INTEGER,
            comparison_id INTEGER,
            issued_at TEXT NOT NULL,
            completeness TEXT,
            payload_json TEXT NOT NULL,
            corrections_json TEXT,
            created_at TEXT NOT NULL,
            FOREIGN KEY (invoice_id) REFERENCES invoices(id) ON DELETE CASCADE
        )""",
        """CREATE TABLE audit_logs (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            entity TEXT NOT NULL,
            entity_id TEXT,
            action TEXT NOT NULL,
            details TEXT,
            created_at TEXT NOT NULL
        )""",
        """CREATE TABLE analysis_records (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            created_at TEXT NOT NULL,
            mode TEXT NOT NULL,
            status TEXT NOT NULL,
            total TEXT,
            snapshot_json TEXT NOT NULL
        )""",
        "CREATE INDEX idx_analysis_created ON analysis_records(created_at)",
        "CREATE INDEX idx_items_invoice ON invoice_items(invoice_id)",
        "CREATE INDEX idx_fields_invoice ON extracted_invoice_fields(invoice_id)",
        "CREATE INDEX idx_adj_invoice ON invoice_adjustments(invoice_id)",
        "CREATE INDEX idx_ref_karat_date ON gold_reference_prices(karat, price_date)",
        "CREATE INDEX idx_calc_invoice ON workmanship_calculations(invoice_id)",
        "CREATE INDEX idx_passport_invoice ON deal_passports(invoice_id)"
    )
}
