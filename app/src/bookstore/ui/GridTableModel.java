package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.common.Fmt;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 将 Db.Row 列表映射为 JTable 模型，支持按列自定义格式化。 */
public final class GridTableModel extends AbstractTableModel {

    private static final long serialVersionUID = 1L;

    public interface Format {
        String format(Row row, String key);
    }

    public static final Format MONEY = (r, k) -> Fmt.money(r.money(k));
    public static final Format LABEL = (r, k) -> Fmt.label(r.str(k));
    public static final Format DATE = (r, k) -> Fmt.date(r.get(k));
    public static final Format INT = (r, k) -> String.valueOf(r.integer(k));
    public static final Format NUM2 = (r, k) -> String.format("%.2f", r.money(k).doubleValue());

    private List<Row> rows = new ArrayList<>();
    private final String[] keys;
    private final String[] heads;
    private final Map<String, Format> formats = new HashMap<>();

    public GridTableModel(String[] heads, String[] keys) {
        this.heads = heads;
        this.keys = keys;
    }

    public GridTableModel format(String key, Format f) {
        formats.put(key, f);
        return this;
    }

    public void setRows(List<Row> data) {
        rows = data == null ? new ArrayList<>() : data;
        fireTableDataChanged();
    }

    public Row rowAt(int modelRow) {
        return rows.get(modelRow);
    }

    public List<Row> rows() {
        return rows;
    }

    @Override
    public int getRowCount() {
        return rows.size();
    }

    @Override
    public int getColumnCount() {
        return heads.length;
    }

    @Override
    public String getColumnName(int col) {
        return heads[col];
    }

    @Override
    public boolean isCellEditable(int r, int c) {
        return false;
    }

    @Override
    public Object getValueAt(int r, int c) {
        Row row = rows.get(r);
        String key = keys[c];
        Format f = formats.get(key);
        if (f != null) return f.format(row, key);
        Object v = row.get(key);
        return v == null ? "" : v;
    }

    /** 让表格列宽自适应内容（简要策略）。 */
    public void autoWidths(javax.swing.JTable table, int... widths) {
        for (int i = 0; i < widths.length && i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
    }
}
