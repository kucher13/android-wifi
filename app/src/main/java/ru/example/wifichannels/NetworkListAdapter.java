package ru.example.wifichannels;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Renders {@link NetworkRow} items, highlighting the connected network. */
final class NetworkListAdapter extends BaseAdapter {
    private final LayoutInflater inflater;
    private final List<NetworkRow> rows = new ArrayList<>();

    NetworkListAdapter(LayoutInflater inflater) {
        this.inflater = inflater;
    }

    void setRows(List<NetworkRow> newRows) {
        rows.clear();
        rows.addAll(newRows);
        notifyDataSetChanged();
    }

    NetworkRow getRow(int position) {
        return rows.get(position);
    }

    @Override
    public int getCount() {
        return rows.size();
    }

    @Override
    public NetworkRow getItem(int position) {
        return rows.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        TextView textView;
        if (convertView instanceof TextView) {
            textView = (TextView) convertView;
        } else {
            textView = (TextView) inflater.inflate(R.layout.item_network, parent, false);
        }
        NetworkRow row = rows.get(position);
        textView.setText(row.text);
        textView.setBackgroundResource(
                row.connected
                        ? R.drawable.connected_network_background
                        : android.R.color.transparent);
        return textView;
    }
}
