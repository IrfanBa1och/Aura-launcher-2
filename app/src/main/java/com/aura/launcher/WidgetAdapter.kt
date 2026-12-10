package com.aura.launcher

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView

class WidgetAdapter(private val context: Context, private val widgets: List<AppWidgetProviderInfo>) : BaseAdapter() {
    override fun getCount(): Int = widgets.size
    override fun getItem(position: Int): Any = widgets[position]
    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_widget, parent, false)
        val widget = widgets[position]
        val img = view.findViewById<ImageView>(R.id.widgetPreview)
        val txt = view.findViewById<TextView>(R.id.widgetName)
        
        if (widget.previewImage != null) {
            img.setImageDrawable(widget.previewImage)
        } else {
            img.setImageResource(android.R.drawable.ic_menu_gallery) // Fallback
        }
        
        txt.text = widget.label
        return view
    }
}
