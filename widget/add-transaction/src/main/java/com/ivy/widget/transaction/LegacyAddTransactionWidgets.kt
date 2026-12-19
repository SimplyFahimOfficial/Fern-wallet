// Compatibility only: these two classes keep the names builds from before the package rename were installed
// with. A home-screen widget is stored by its provider's class name, so without them every placed widget
// would disappear on update. They add no behaviour and are hidden from the widget picker
// (xml/legacy_*_widget_info.xml); new widgets are the com.fernwallet receivers.
package com.ivy.widget.transaction

class AddTransactionWidget : com.fernwallet.widget.transaction.AddTransactionWidget()

class AddTransactionWidgetCompact : com.fernwallet.widget.transaction.AddTransactionWidgetCompact()
