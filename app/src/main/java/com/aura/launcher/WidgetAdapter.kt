package com.aura.launcher

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.drawable.Drawable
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
        
        // This explicitly extracts the Drawable. If it's null, it falls back to the system gallery icon.
        val preview: Drawable? = widget.previewImage
        if (preview != null) {
            img.setImageDrawable(preview)
        } else {
            // Fallback using an Int resource ID
            img.setImageResource(android.R.drawable.ic_menu_gallery)
        }
        
        txt.text = widget.label ?: "Widget"
        return view
    }
}
