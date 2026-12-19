// The Quick Settings tile is declared under this name, the one builds from before the package rename were
// installed with: the system stores a user's added tile by component name and drops it if it goes missing.
// The only tile entry in the manifest, so there is no duplicate in the tile editor.
package com.ivy.wallet

class PaymentTileService : com.fernwallet.wallet.PaymentTileService()
