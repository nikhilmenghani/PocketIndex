/*
 * Copyright (C) 2026 Gabriel Fontán (BobbyESP)
 * Modified for PocketIndex. GPL-3.0.
 */
package dev.pocketindex

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.google.mlkit.vision.documentscanner.*
import org.json.JSONObject

class Main : ComponentActivity() {
    private val model: PocketModel by viewModels()
    private var exportRow:String?=null
    private val importer=registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
        if(uris.isNotEmpty())model.importUris(uris)
    }
    private val bundle=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){pendingBundle=uri;model.screen="bundle"}
    }
    internal var pendingBundle:Uri?=null
    private val exporter=registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")){uri->
        val row=model.vault.entries.objects().find{it.optString("id")==exportRow}
        if(uri!=null&&row!=null)model.export(row,uri)
    }
    private val scanner=registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
        model.progress=null
        if(result.resultCode==Activity.RESULT_OK){
            val scan=GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val uri=scan?.pdf?.uri
            if(uri!=null)model.importUris(listOf(uri),true)
            else model.message="Scanner returned no PDF. Please try again."
        }
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        exportRow=savedInstanceState?.getString("exportRow")
        pendingBundle=savedInstanceState?.getString("bundleUri")?.let(Uri::parse)
        setContent { PocketApp(model,
            scan={startScanner()},importFiles={importer.launch(arrayOf("*/*"))},
            importBundle={bundle.launch(arrayOf("*/*"))},
            saveCopy={row->exportRow=row.getString("id");exporter.launch(row.optString("file"))},
            openBundle={password-> pendingBundle?.let{model.importBundle(it,password.toCharArray())}}
        ) }
    }
    override fun onSaveInstanceState(outState:Bundle){
        super.onSaveInstanceState(outState)
        outState.putString("exportRow",exportRow)
        outState.putString("bundleUri",pendingBundle?.toString())
    }
    private fun startScanner(){
        if(model.progress!=null)return
        model.progress="Opening scanner"
        val options=GmsDocumentScannerOptions.Builder().setGalleryImportAllowed(true).setPageLimit(50)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF,GmsDocumentScannerOptions.RESULT_FORMAT_JPEG).build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(this)
            .addOnSuccessListener {sender->
                // The registry restores the result if capture outlives this activity/process.
                model.progress=null
                scanner.launch(IntentSenderRequest.Builder(sender).build())
            }.addOnFailureListener{
                model.progress=null;model.message="The Google document scanner is unavailable. Update Google Play services or import a scan."
            }
    }
}
